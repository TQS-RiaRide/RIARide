package com.riaride.trips.internal.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.riaride.FixedClockConfiguration;
import com.riaride.fleet.ReservedVehicle;
import com.riaride.maintenance.GuestProblemReports;
import com.riaride.trips.internal.domain.Reservation;
import com.riaride.trips.internal.domain.Trip;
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
// (RIA-133). The ticket is opened for that trip's bike, never for a bike the guest names, and only
// once per trip; a trip that is still starting, or that failed, gave the guest no bike.
@ExtendWith(MockitoExtension.class)
class ReportProblemServiceTest {

  private static final Instant NOW = FixedClockConfiguration.NOW;
  private static final String KEYCLOAK_ID = "8c1f6a52-4d3e-4b9a-9f0e-1a2b3c4d5e6f";
  private static final UUID GUEST = UUID.fromString("00000000-0000-0000-0000-0000000c0001");
  private static final UUID TICKET = UUID.fromString("00000000-0000-0000-0000-0000000f0001");

  @Mock private TripQueryService trips;

  @Mock private TripRepository repository;

  @Mock private GuestProblemReports reports;

  private ReportProblemService service;

  @BeforeEach
  void setUp() {
    service =
        new ReportProblemService(
            trips, repository, reports, Clock.fixed(NOW.plusSeconds(60), ZoneOffset.UTC));
  }

  private Trip tripInUse() {
    var reservation =
        Reservation.hold(
            UUID.randomUUID(),
            new ReservedVehicle(UUID.randomUUID(), "EB-301", UUID.randomUUID()),
            NOW,
            Duration.ofMinutes(15));
    var trip = Trip.requestStart(reservation, GUEST, NOW);
    trip.confirmUnlock(NOW.plusSeconds(5), NOW.plusSeconds(5), Duration.ofSeconds(30));
    return trip;
  }

  @Requirement("RIA-133")
  @Test
  void shouldOpenATicketForTheBikeOfTheGuestsTripAndRememberIt() {
    var trip = tripInUse();
    when(trips.findForGuest(KEYCLOAK_ID, trip.getId())).thenReturn(Optional.of(trip));
    when(reports.reportByGuest("EB-301", "The brake squeals")).thenReturn(TICKET);

    var ticketId = service.report(KEYCLOAK_ID, trip.getId(), "The brake squeals");

    assertThat(ticketId).contains(TICKET);
    assertThat(trip.getProblemTicketId()).isEqualTo(TICKET);
    verify(repository).save(trip);
  }

  @Requirement("RIA-133")
  @Test
  void shouldAnswerEmptyForATripThatIsNotTheGuests() {
    var tripId = UUID.randomUUID();
    when(trips.findForGuest(KEYCLOAK_ID, tripId)).thenReturn(Optional.empty());

    assertThat(service.report(KEYCLOAK_ID, tripId, "Squeals")).isEmpty();

    verifyNoInteractions(reports);
  }

  @Requirement("RIA-133")
  @Test
  void shouldRefuseATripThatNeverGaveTheGuestTheBike() {
    var reservation =
        Reservation.hold(
            UUID.randomUUID(),
            new ReservedVehicle(UUID.randomUUID(), "EB-301", UUID.randomUUID()),
            NOW,
            Duration.ofMinutes(15));
    var starting = Trip.requestStart(reservation, GUEST, NOW);
    when(trips.findForGuest(KEYCLOAK_ID, starting.getId())).thenReturn(Optional.of(starting));

    assertThatThrownBy(() -> service.report(KEYCLOAK_ID, starting.getId(), "Squeals"))
        .isInstanceOf(ProblemNotReportableException.class);

    verifyNoInteractions(reports);
  }

  @Requirement("RIA-133")
  @Test
  void shouldRefuseATripThatEndedMoreThanThirtyMinutesAgo() {
    var trip = tripInUse();
    trip.end(UUID.randomUUID(), NOW.plusSeconds(60).minus(Duration.ofMinutes(31)));
    when(trips.findForGuest(KEYCLOAK_ID, trip.getId())).thenReturn(Optional.of(trip));

    assertThatThrownBy(() -> service.report(KEYCLOAK_ID, trip.getId(), "Squeals"))
        .isInstanceOf(ProblemNotReportableException.class);

    verifyNoInteractions(reports);
  }

  @Requirement("RIA-133")
  @Test
  void shouldRefuseASecondReportForTheSameTrip() {
    var trip = tripInUse();
    trip.recordProblem(TICKET);
    when(trips.findForGuest(KEYCLOAK_ID, trip.getId())).thenReturn(Optional.of(trip));

    assertThatThrownBy(() -> service.report(KEYCLOAK_ID, trip.getId(), "Squeals again"))
        .isInstanceOf(ProblemAlreadyReportedException.class);

    verifyNoInteractions(reports);
  }
}
