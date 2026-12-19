package com.riaride.trips.internal.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.riaride.FixedClockConfiguration;
import com.riaride.accounts.ActiveGuest;
import com.riaride.accounts.GuestDirectory;
import com.riaride.fleet.ReservedVehicle;
import com.riaride.fleet.VehicleBatteryTooLowException;
import com.riaride.fleet.VehicleNotBookableException;
import com.riaride.fleet.VehicleReservations;
import com.riaride.fleet.VehicleType;
import com.riaride.passes.PassUsage;
import com.riaride.passes.UsablePass;
import com.riaride.passes.UsageRules;
import com.riaride.trips.internal.domain.Reservation;
import com.riaride.trips.internal.domain.ReservationStatus;
import com.riaride.trips.internal.domain.Trip;
import com.riaride.trips.internal.domain.TripStatus;
import com.riaride.trips.internal.persistence.ReservationRepository;
import com.riaride.trips.internal.persistence.TripRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvFileSource;
import org.springframework.context.ApplicationEventPublisher;

// Pairwise test (PICT, T7) covering vehicle type x hotel rule x vehicle status x battery x action
// (RIA-3823, BR12, BR14).
class VehicleBookingPolicyPairwiseTest {

  private static final Instant NOW = FixedClockConfiguration.NOW;
  private static final String KEYCLOAK_ID = "kc-pairwise-guest";
  private static final UUID GUEST = UUID.fromString("00000000-0000-0000-0000-0000000c0099");
  private static final UUID STAY = UUID.fromString("00000000-0000-0000-0000-0000000d0099");
  private static final UUID HOTEL = UUID.fromString("00000000-0000-0000-0000-000000000001");
  private static final UUID PASS =
      UUID.fromString("00000000-0000-0000-0000-0000000p0099".replace('p', 'a'));
  private static final UUID HUB = UUID.fromString("00000000-0000-0000-0000-00000000a099");
  private static final TripsProperties PROPERTIES =
      new TripsProperties(Duration.ofSeconds(30), Duration.ofMinutes(15));

  @Requirement("RIA-3823")
  @ParameterizedTest(name = "{0} x {1} x {2} x {3}% x {4} -> {5}")
  @CsvFileSource(resources = "/pict/vehicle-booking-policy-cases.csv", numLinesToSkip = 1)
  void shouldEnforceVehicleTypeBatteryAndAvailabilityRules(
      VehicleType vehicleType,
      String hotelRule,
      String vehicleStatus,
      int batteryPct,
      String action,
      String expectedOutcome) {
    var guests = mock(GuestDirectory.class);
    var passes = mock(PassUsage.class);
    var usageRules = mock(UsageRules.class);
    var vehicles = mock(VehicleReservations.class);
    var reservations = mock(ReservationRepository.class);
    var trips = mock(TripRepository.class);

    var code = vehicleType == VehicleType.E_SCOOTER ? "ES-901" : "EB-901";
    var allowed =
        "BOTH".equals(hotelRule)
            || ("E_BIKE_ONLY".equals(hotelRule) && vehicleType == VehicleType.E_BIKE)
            || ("E_SCOOTER_ONLY".equals(hotelRule) && vehicleType == VehicleType.E_SCOOTER);

    when(guests.findActiveGuest(KEYCLOAK_ID))
        .thenReturn(Optional.of(new ActiveGuest(GUEST, STAY, HOTEL, LocalDate.of(2026, 12, 2))));
    when(passes.findUsablePass(GUEST)).thenReturn(Optional.of(new UsablePass(PASS)));
    when(trips.existsByPassIdAndStatusIn(PASS, TripStatus.ACTIVE)).thenReturn(false);
    when(reservations.findByPassIdAndStatus(PASS, ReservationStatus.ACTIVE))
        .thenReturn(Optional.empty());
    when(vehicles.requireTypeByCode(code)).thenReturn(vehicleType);
    when(usageRules.isVehicleTypeAllowed(HOTEL, vehicleType)).thenReturn(allowed);

    if (allowed) {
      if ("AVAILABLE".equals(vehicleStatus) && batteryPct < 20) {
        when(vehicles.reserve(code)).thenThrow(new VehicleBatteryTooLowException(20));
      } else if (!"AVAILABLE".equals(vehicleStatus)) {
        when(vehicles.reserve(code)).thenThrow(new VehicleNotBookableException());
      } else {
        when(vehicles.reserve(code))
            .thenReturn(new ReservedVehicle(UUID.randomUUID(), code, vehicleType, HUB));
        when(reservations.saveAndFlush(any(Reservation.class)))
            .thenAnswer(inv -> inv.getArgument(0));
        when(trips.saveAndFlush(any(Trip.class))).thenAnswer(inv -> inv.getArgument(0));
      }
    }

    var events = mock(ApplicationEventPublisher.class);
    var clock = Clock.fixed(NOW, ZoneOffset.UTC);
    var bookService =
        new BookBikeService(
            guests, passes, usageRules, vehicles, reservations, trips, clock, PROPERTIES);
    var startService =
        new StartTripService(
            guests, passes, usageRules, vehicles, reservations, trips, events, clock, PROPERTIES);

    Runnable run =
        "BOOK".equals(action)
            ? () -> bookService.book(new BookBikeCommand(KEYCLOAK_ID, code))
            : () -> startService.start(new StartTripCommand(KEYCLOAK_ID, code));

    switch (expectedOutcome) {
      case "ALLOWED" -> {
        if ("BOOK".equals(action)) {
          assertThat(bookService.book(new BookBikeCommand(KEYCLOAK_ID, code)).getVehicleCode())
              .isEqualTo(code);
        } else {
          assertThat(startService.start(new StartTripCommand(KEYCLOAK_ID, code)).getVehicleCode())
              .isEqualTo(code);
        }
      }
      case "VEHICLE_TYPE_NOT_ALLOWED" ->
          assertThatThrownBy(run::run).isInstanceOf(VehicleTypeNotAllowedException.class);
      case "BATTERY_TOO_LOW" ->
          assertThatThrownBy(run::run).isInstanceOf(VehicleBatteryTooLowException.class);
      case "NOT_AVAILABLE" ->
          assertThatThrownBy(run::run).isInstanceOf(VehicleNotBookableException.class);
      default -> throw new IllegalArgumentException("Unexpected outcome: " + expectedOutcome);
    }
  }
}
