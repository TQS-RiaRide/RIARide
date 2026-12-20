package com.riaride.trips.internal.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.riaride.FixedClockConfiguration;
import com.riaride.fleet.ReservedVehicle;
import com.riaride.fleet.VehicleType;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;

// Unit test (Surefire): a guest may report a problem with the bike of a trip in use or just ENDED,
// once per trip (RIA-133). A trip that is still starting or that failed never gave them the bike.
class TripProblemTest {

  private static final Instant REQUESTED = FixedClockConfiguration.NOW;
  private static final Duration TIMEOUT = Duration.ofSeconds(30);
  private static final Duration WINDOW = Duration.ofMinutes(30);
  private static final Instant ENDED = REQUESTED.plus(Duration.ofMinutes(20));
  private static final UUID GUEST = UUID.fromString("6a1e7f3b-4c2d-4e8f-9a0b-1c2d3e4f5a60");
  private static final UUID PASS = UUID.fromString("0ca7add9-0d29-380f-80b5-f8bed8397bea");
  private static final UUID HUB = UUID.fromString("00000000-0000-0000-0000-00000000a001");
  private static final UUID TICKET = UUID.fromString("00000000-0000-0000-0000-0000000f0001");

  private static Trip startingTrip() {
    var reservation =
        Reservation.hold(
            PASS,
            new ReservedVehicle(UUID.randomUUID(), "EB-301", VehicleType.E_BIKE, HUB),
            REQUESTED,
            Duration.ofMinutes(15));
    return Trip.requestStart(reservation, GUEST, REQUESTED);
  }

  private static Trip tripInUse() {
    var trip = startingTrip();
    trip.confirmUnlock(REQUESTED.plusSeconds(5), REQUESTED.plusSeconds(5), TIMEOUT);
    return trip;
  }

  @Requirement("RIA-3830")
  @Test
  void shouldAllowAProblemReportOnATripInUse() {
    assertThat(tripInUse().canReportProblem(REQUESTED.plusSeconds(60), WINDOW)).isTrue();
  }

  @Requirement("RIA-3830")
  @Test
  void shouldAllowAProblemReportOnATripThatEnded() {
    var trip = tripInUse();
    trip.end(UUID.randomUUID(), ENDED);

    assertThat(trip.canReportProblem(ENDED.plus(WINDOW), WINDOW)).isTrue();
  }

  // The bike may have been taken by someone else since: a report after the window could flag
  // another guest's bike.
  @Requirement("RIA-3830")
  @Test
  void shouldNotAllowAProblemReportOnceTheWindowAfterTheEndHasPassed() {
    var trip = tripInUse();
    trip.end(UUID.randomUUID(), ENDED);

    assertThat(trip.canReportProblem(ENDED.plus(WINDOW).plusSeconds(1), WINDOW)).isFalse();
  }

  @Requirement("RIA-3830")
  @Test
  void shouldNotAllowAProblemReportOnATripStillStarting() {
    assertThat(startingTrip().canReportProblem(REQUESTED, WINDOW)).isFalse();
  }

  @Requirement("RIA-3830")
  @Test
  void shouldNotAllowAProblemReportOnATripThatFailed() {
    var trip = startingTrip();
    trip.confirmUnlock(
        REQUESTED.plus(TIMEOUT).plusSeconds(1), REQUESTED.plus(TIMEOUT).plusSeconds(1), TIMEOUT);

    assertThat(trip.getStatus()).isEqualTo(TripStatus.FAILED);
    assertThat(trip.canReportProblem(REQUESTED.plus(TIMEOUT).plusSeconds(2), WINDOW)).isFalse();
  }

  @Requirement("RIA-3830")
  @Test
  void shouldRememberTheTicketAndRefuseASecondReport() {
    var trip = tripInUse();

    trip.recordProblem(TICKET);

    assertThat(trip.getProblemTicketId()).isEqualTo(TICKET);
    assertThat(trip.hasProblemReported()).isTrue();
    assertThatThrownBy(() -> trip.recordProblem(UUID.randomUUID()))
        .isInstanceOf(IllegalStateException.class);
  }
}
