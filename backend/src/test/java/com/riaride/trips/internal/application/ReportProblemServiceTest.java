package com.riaride.trips.internal.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.riaride.FixedClockConfiguration;
import com.riaride.accounts.GuestDirectory;
import com.riaride.fleet.ReservedVehicle;
import com.riaride.fleet.VehicleType;
import com.riaride.maintenance.GuestProblemReports;
import com.riaride.trips.internal.domain.Reservation;
import com.riaride.trips.internal.domain.Trip;
import com.riaride.trips.internal.domain.TripStatus;
import com.riaride.trips.internal.persistence.TripProblemTarget;
import com.riaride.trips.internal.persistence.TripRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

// Unit test (Surefire): a guest reports a problem with the bike of one of their own trips
// (RIA-3830). The ticket is opened for that trip's bike, never for a bike the guest names, and only
// once per trip; a trip that is still starting, or that failed, gave the guest no bike.
@ExtendWith(MockitoExtension.class)
class ReportProblemServiceTest {

  private static final Instant NOW = FixedClockConfiguration.NOW;
  private static final String KEYCLOAK_ID = "8c1f6a52-4d3e-4b9a-9f0e-1a2b3c4d5e6f";
  private static final UUID GUEST = UUID.fromString("00000000-0000-0000-0000-0000000c0001");
  private static final UUID TICKET = UUID.fromString("00000000-0000-0000-0000-0000000f0001");
  private static final UUID OTHER_TICKET = UUID.fromString("00000000-0000-0000-0000-0000000f0002");

  @Mock private GuestDirectory guests;

  @Mock private TripRepository repository;

  @Mock private GuestProblemReports reports;

  private ReportProblemService service;

  @BeforeEach
  void setUp() {
    service =
        new ReportProblemService(
            guests, repository, reports, Clock.fixed(NOW.plusSeconds(60), ZoneOffset.UTC));
  }

  private Trip tripInUse() {
    var reservation =
        Reservation.hold(
            UUID.randomUUID(),
            new ReservedVehicle(UUID.randomUUID(), "EB-301", VehicleType.E_BIKE, UUID.randomUUID()),
            NOW,
            Duration.ofMinutes(15));
    var trip = Trip.requestStart(reservation, GUEST, NOW);
    trip.confirmUnlock(NOW.plusSeconds(5), NOW.plusSeconds(5), Duration.ofSeconds(30));
    return trip;
  }

  private static TripProblemTarget targetOf(Trip trip) {
    return target(
        trip.getStatus(), trip.getEndedAt(), trip.getVehicleCode(), trip.getProblemTicketId());
  }

  private static TripProblemTarget target(
      TripStatus status, Instant endedAt, String vehicleCode, UUID problemTicketId) {
    return new TripProblemTarget() {
      @Override
      public TripStatus getStatus() {
        return status;
      }

      @Override
      public Instant getEndedAt() {
        return endedAt;
      }

      @Override
      public String getVehicleCode() {
        return vehicleCode;
      }

      @Override
      public UUID getProblemTicketId() {
        return problemTicketId;
      }
    };
  }

  @Requirement("RIA-3830")
  @Test
  void shouldOpenATicketForTheBikeOfTheGuestsTripAndRememberIt() {
    var trip = tripInUse();
    when(guests.findGuestId(KEYCLOAK_ID)).thenReturn(Optional.of(GUEST));
    when(repository.findProblemTargetByIdAndGuestId(trip.getId(), GUEST))
        .thenReturn(Optional.of(targetOf(trip)));
    when(reports.reportByGuest("EB-301", "The brake squeals")).thenReturn(TICKET);
    when(repository.findByIdForUpdate(trip.getId())).thenReturn(Optional.of(trip));

    var ticketId = service.report(KEYCLOAK_ID, trip.getId(), "The brake squeals");

    assertThat(ticketId).contains(TICKET);
    assertThat(trip.getProblemTicketId()).isEqualTo(TICKET);
  }

  @Requirement("RIA-3830")
  @Test
  void shouldAnswerEmptyForAnUnknownGuest() {
    var tripId = UUID.randomUUID();
    when(guests.findGuestId(KEYCLOAK_ID)).thenReturn(Optional.empty());

    assertThat(service.report(KEYCLOAK_ID, tripId, "Squeals")).isEmpty();

    verifyNoInteractions(repository, reports);
  }

  @Requirement("RIA-3830")
  @Test
  void shouldAnswerEmptyForATripThatIsNotTheGuests() {
    var tripId = UUID.randomUUID();
    when(guests.findGuestId(KEYCLOAK_ID)).thenReturn(Optional.of(GUEST));
    when(repository.findProblemTargetByIdAndGuestId(tripId, GUEST)).thenReturn(Optional.empty());

    assertThat(service.report(KEYCLOAK_ID, tripId, "Squeals")).isEmpty();

    verifyNoInteractions(reports);
  }

  @Requirement("RIA-3830")
  @Test
  void shouldRefuseATripThatNeverGaveTheGuestTheBike() {
    var reservation =
        Reservation.hold(
            UUID.randomUUID(),
            new ReservedVehicle(UUID.randomUUID(), "EB-301", VehicleType.E_BIKE, UUID.randomUUID()),
            NOW,
            Duration.ofMinutes(15));
    var starting = Trip.requestStart(reservation, GUEST, NOW);
    when(guests.findGuestId(KEYCLOAK_ID)).thenReturn(Optional.of(GUEST));
    when(repository.findProblemTargetByIdAndGuestId(starting.getId(), GUEST))
        .thenReturn(Optional.of(targetOf(starting)));

    assertThatThrownBy(() -> service.report(KEYCLOAK_ID, starting.getId(), "Squeals"))
        .isInstanceOf(ProblemNotReportableException.class);

    verifyNoInteractions(reports);
  }

  @Requirement("RIA-3830")
  @Test
  void shouldRefuseATripThatEndedMoreThanThirtyMinutesAgo() {
    var trip = tripInUse();
    trip.end(UUID.randomUUID(), NOW.plusSeconds(60).minus(Duration.ofMinutes(31)));
    when(guests.findGuestId(KEYCLOAK_ID)).thenReturn(Optional.of(GUEST));
    when(repository.findProblemTargetByIdAndGuestId(trip.getId(), GUEST))
        .thenReturn(Optional.of(targetOf(trip)));

    assertThatThrownBy(() -> service.report(KEYCLOAK_ID, trip.getId(), "Squeals"))
        .isInstanceOf(ProblemNotReportableException.class);

    verifyNoInteractions(reports);
  }

  @Requirement("RIA-3830")
  @Test
  void shouldRefuseASecondReportForTheSameTrip() {
    var trip = tripInUse();
    trip.recordProblem(TICKET);
    when(guests.findGuestId(KEYCLOAK_ID)).thenReturn(Optional.of(GUEST));
    when(repository.findProblemTargetByIdAndGuestId(trip.getId(), GUEST))
        .thenReturn(Optional.of(targetOf(trip)));

    assertThatThrownBy(() -> service.report(KEYCLOAK_ID, trip.getId(), "Squeals again"))
        .isInstanceOf(ProblemAlreadyReportedException.class);

    verifyNoInteractions(reports);
  }

  @Requirement("RIA-3830")
  @Test
  void shouldRefuseWhenAConcurrentReportAlreadyRecordedATicketBeforeTheTripLock() {
    var trip = tripInUse();
    when(guests.findGuestId(KEYCLOAK_ID)).thenReturn(Optional.of(GUEST));
    when(repository.findProblemTargetByIdAndGuestId(trip.getId(), GUEST))
        .thenReturn(Optional.of(target(TripStatus.IN_USE, null, "EB-301", null)));
    when(reports.reportByGuest("EB-301", "Squeals again")).thenReturn(OTHER_TICKET);
    trip.recordProblem(TICKET);
    when(repository.findByIdForUpdate(trip.getId())).thenReturn(Optional.of(trip));

    assertThatThrownBy(() -> service.report(KEYCLOAK_ID, trip.getId(), "Squeals again"))
        .isInstanceOf(ProblemAlreadyReportedException.class);

    assertThat(trip.getProblemTicketId()).isEqualTo(TICKET);
  }

  @Requirement("RIA-3830")
  @Test
  void shouldRefuseWhenTheTripIsGoneBeforeTheTripLock() {
    var trip = tripInUse();
    when(guests.findGuestId(KEYCLOAK_ID)).thenReturn(Optional.of(GUEST));
    when(repository.findProblemTargetByIdAndGuestId(trip.getId(), GUEST))
        .thenReturn(Optional.of(targetOf(trip)));
    when(reports.reportByGuest("EB-301", "The brake squeals")).thenReturn(TICKET);
    when(repository.findByIdForUpdate(trip.getId())).thenReturn(Optional.empty());

    assertThatThrownBy(() -> service.report(KEYCLOAK_ID, trip.getId(), "The brake squeals"))
        .isInstanceOf(ProblemNotReportableException.class);
  }
}
