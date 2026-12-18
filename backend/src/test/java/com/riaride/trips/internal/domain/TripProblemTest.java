package com.riaride.trips.internal.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.riaride.FixedClockConfiguration;
import com.riaride.fleet.ReservedVehicle;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;

// Unit test (Surefire): a guest may report a problem with the bike of a trip in use or just ended,
// once per trip (RIA-133). A trip that is still starting or that failed never gave them the bike.
class TripProblemTest {

  private static final Instant REQUESTED = FixedClockConfiguration.NOW;
  private static final Duration TIMEOUT = Duration.ofSeconds(30);
  private static final UUID GUEST = UUID.fromString("6a1e7f3b-4c2d-4e8f-9a0b-1c2d3e4f5a60");
  private static final UUID PASS = UUID.fromString("0ca7add9-0d29-380f-80b5-f8bed8397bea");
  private static final UUID HUB = UUID.fromString("00000000-0000-0000-0000-00000000a001");
  private static final UUID TICKET = UUID.fromString("00000000-0000-0000-0000-0000000f0001");

  private static Trip startingTrip() {
    var reservation =
        Reservation.hold(
            PASS,
            new ReservedVehicle(UUID.randomUUID(), "EB-301", HUB),
            REQUESTED,
            Duration.ofMinutes(15));
    return Trip.requestStart(reservation, GUEST, REQUESTED);
  }

  private static Trip tripInUse() {
    var trip = startingTrip();
    trip.confirmUnlock(REQUESTED.plusSeconds(5), REQUESTED.plusSeconds(5), TIMEOUT);
    return trip;
  }

  @Requirement("RIA-133")
  @Test
  void shouldAllowAProblemReportOnATripInUse() {
    assertThat(tripInUse().canReportProblem()).isTrue();
  }

  @Requirement("RIA-133")
  @Test
  void shouldAllowAProblemReportOnATripThatEnded() {
    var trip = tripInUse();
    trip.end(UUID.randomUUID(), REQUESTED.plus(Duration.ofMinutes(20)));

    assertThat(trip.canReportProblem()).isTrue();
  }

  @Requirement("RIA-133")
  @Test
  void shouldNotAllowAProblemReportOnATripStillStarting() {
    assertThat(startingTrip().canReportProblem()).isFalse();
  }

  @Requirement("RIA-133")
  @Test
  void shouldNotAllowAProblemReportOnATripThatFailed() {
    var trip = startingTrip();
    trip.confirmUnlock(
        REQUESTED.plus(TIMEOUT).plusSeconds(1), REQUESTED.plus(TIMEOUT).plusSeconds(1), TIMEOUT);

    assertThat(trip.getStatus()).isEqualTo(TripStatus.FAILED);
    assertThat(trip.canReportProblem()).isFalse();
  }

  @Requirement("RIA-133")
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
