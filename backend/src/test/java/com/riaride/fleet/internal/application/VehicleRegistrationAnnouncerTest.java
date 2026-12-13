package com.riaride.fleet.internal.application;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.riaride.fleet.internal.domain.BatteryLevel;
import com.riaride.fleet.internal.domain.BookingBatteryPolicy;
import com.riaride.fleet.internal.domain.Hub;
import com.riaride.fleet.internal.domain.HubKind;
import com.riaride.fleet.internal.domain.LockState;
import com.riaride.fleet.internal.domain.TelemetryReading;
import com.riaride.fleet.internal.domain.Vehicle;
import com.riaride.fleet.internal.domain.VehicleStatus;
import com.riaride.fleet.internal.domain.VehicleType;
import com.riaride.fleet.internal.persistence.HubRepository;
import com.riaride.fleet.internal.persistence.VehicleRepository;
import com.riaride.telemetry.VehicleRegistrations;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

// Unit test (Surefire): the fleet tells the simulator which bikes exist (RIA-1143), when one is
// registered and, for the bikes already stored, when the platform starts.
@ExtendWith(MockitoExtension.class)
class VehicleRegistrationAnnouncerTest {

  private static final Instant NOW = Instant.parse("2026-12-11T10:00:00Z");

  @Mock private VehicleRegistrations registrations;

  @Mock private VehicleRepository vehicles;

  @Mock private HubRepository hubs;

  private VehicleRegistrationAnnouncer announcer;

  private final Hub salinas =
      Hub.register("Marés Salinas", HubKind.HOTEL, UUID.randomUUID(), 40.6510, -8.6820, 8);

  @BeforeEach
  void setUp() {
    announcer = new VehicleRegistrationAnnouncer(registrations, vehicles, hubs);
  }

  private Vehicle bike(String code) {
    return Vehicle.register(code, VehicleType.E_BIKE, salinas.getId());
  }

  private Vehicle ridden(String code) {
    var vehicle = bike(code);
    // Docked and locked, then reserved and unlocked as a trip does it: a bike that reports itself
    // unlocked before it is reserved is not bookable (RIA-1134).
    vehicle.recordTelemetry(
        new TelemetryReading(
            UUID.randomUUID(),
            NOW.minusSeconds(60),
            BatteryLevel.of(80),
            LockState.LOCKED,
            salinas.getId(),
            40.6510,
            -8.6820),
        NOW);
    vehicle.reserve(new BookingBatteryPolicy(20));
    vehicle.startRide();
    vehicle.recordTelemetry(
        new TelemetryReading(
            UUID.randomUUID(),
            NOW,
            BatteryLevel.of(80),
            LockState.UNLOCKED,
            null,
            40.6444,
            -8.7001),
        NOW);
    return vehicle;
  }

  @Requirement("RIA-57")
  @Test
  void shouldAnnounceARegisteredBikeAtItsHub() {
    announcer.on(new VehicleRegistered("EB-401", salinas.getId(), 40.6510, -8.6820));

    verify(registrations).announce("EB-401", salinas.getId().toString(), 40.6510, -8.6820);
  }

  @Requirement("RIA-57")
  @Test
  void shouldAnnounceEveryDockedBikeAtStartup() {
    when(vehicles.findAll()).thenReturn(List.of(bike("EB-401"), bike("EB-402")));
    when(hubs.findAll()).thenReturn(List.of(salinas));

    announcer.announceAll();

    verify(registrations).announce("EB-401", salinas.getId().toString(), 40.6510, -8.6820);
    verify(registrations).announce("EB-402", salinas.getId().toString(), 40.6510, -8.6820);
  }

  @Requirement("RIA-57")
  @Test
  void shouldAnnounceABikeBeingRiddenWithNoHubAtItsLastPosition() {
    when(vehicles.findAll()).thenReturn(List.of(ridden("EB-403")));
    when(hubs.findAll()).thenReturn(List.of(salinas));

    announcer.announceAll();

    verify(registrations).announce("EB-403", null, 40.6444, -8.7001);
  }

  @Requirement("RIA-57")
  @Test
  void shouldNotAnnounceARetiredBike() {
    var retired = bike("EB-404");
    retired.changeStatusAsOperator(VehicleStatus.RETIRED);
    when(vehicles.findAll()).thenReturn(List.of(retired));
    when(hubs.findAll()).thenReturn(List.of(salinas));

    announcer.announceAll();

    verifyNoInteractions(registrations);
  }
}
