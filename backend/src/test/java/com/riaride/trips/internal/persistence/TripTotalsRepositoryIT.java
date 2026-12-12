package com.riaride.trips.internal.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.groups.Tuple.tuple;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.riaride.TestRows;
import com.riaride.TestcontainersConfiguration;
import com.riaride.trips.StartedTrip;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

// Integration test (Failsafe): the trips started in a period, per start hub, for the service KPIs
// (RIA-122, Product Owner decision in RIA-127). A trip counts in the period it started in, with
// its whole trip time; a trip still in use counts, with no trip time yet.
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(TestcontainersConfiguration.class)
@Requirement("RIA-122")
class TripTotalsRepositoryIT {

  private static final Instant FROM = Instant.parse("2026-11-01T00:00:00Z");
  private static final Instant TO = Instant.parse("2026-12-01T00:00:00Z");

  @Autowired private TripRepository trips;

  @Autowired private JdbcTemplate jdbc;

  private UUID passId;
  private UUID bike;
  private UUID centro;
  private UUID praia;

  @BeforeEach
  void hubsBikeAndPass() {
    passId =
        TestRows.pass(jdbc, TestRows.guest(jdbc, "KPIT1234", "kpi.trips@example.test"), "INACTIVE");
    centro = TestRows.hotelHub(jdbc, "Centro KPI", TestRows.MARES_CENTRO);
    praia = TestRows.touristSpot(jdbc, "Praia KPI", 10);
    bike = TestRows.vehicle(jdbc, "EB-KPI1", "AVAILABLE", centro);
  }

  private void trip(UUID startHub, UUID endHub, String startedAt, String endedAt) {
    TestRows.endedTrip(
        jdbc, passId, bike, startHub, endHub, Instant.parse(startedAt), Instant.parse(endedAt));
  }

  @Test
  void shouldAddTheTripsAndTripTimeOfEachStartHub() {
    trip(centro, praia, "2026-11-05T10:00:00Z", "2026-11-05T11:00:00Z");
    trip(centro, centro, "2026-11-06T10:00:00Z", "2026-11-06T10:30:00Z");
    trip(praia, centro, "2026-11-07T10:00:00Z", "2026-11-07T12:00:00Z");

    assertThat(trips.totalsOfTripsStartedBetween(FROM, TO))
        .extracting(
            StartedTripTotals::getHubId,
            StartedTripTotals::getTrips,
            StartedTripTotals::getTripSeconds)
        .containsExactlyInAnyOrder(tuple(centro, 2L, 5400L), tuple(praia, 1L, 7200L));
  }

  @Test
  void shouldCountTheWholeTimeOfATripThatStartedInThePeriodAndEndedAfterIt() {
    trip(centro, centro, "2026-11-30T23:30:00Z", "2026-12-01T01:30:00Z");

    assertThat(trips.totalsOfTripsStartedBetween(FROM, TO))
        .extracting(StartedTripTotals::getTrips, StartedTripTotals::getTripSeconds)
        .containsExactly(tuple(1L, 7200L));
  }

  @Test
  void shouldLeaveOutTripsThatStartedOutsideThePeriod() {
    trip(centro, centro, "2026-10-31T23:30:00Z", "2026-11-01T01:30:00Z");
    trip(centro, centro, "2026-12-01T00:00:00Z", "2026-12-01T01:00:00Z");

    assertThat(trips.totalsOfTripsStartedBetween(FROM, TO)).isEmpty();
  }

  @Test
  void shouldCountATripStillInUseWithNoTripTimeYet() {
    TestRows.tripInUse(jdbc, passId, bike, centro, Instant.parse("2026-11-20T10:00:00Z"));

    assertThat(trips.totalsOfTripsStartedBetween(FROM, TO))
        .extracting(StartedTripTotals::getTrips, StartedTripTotals::getTripSeconds)
        .containsExactly(tuple(1L, 0L));
  }

  // Where each bike went, for the KPIs to find where it was at any time (RIA-1130): every trip that
  // started, in the order it started, ended or not; a trip that failed to start moved no bike.
  // #217 review: the KPIs read only the trips that tell where each bike was in a period: those
  // that overlap it, and for each bike the last one that ended before it and the first one that
  // started after it. A trip that failed to start moved no bike.
  @Test
  void shouldListTheTripsAroundAPeriodWithTheirHubsInTheOrderTheyStarted() {
    final var other = TestRows.vehicle(jdbc, "EB-KPI2", "AVAILABLE", praia);
    trip(centro, praia, "2026-10-01T10:00:00Z", "2026-10-01T11:00:00Z");
    trip(praia, centro, "2026-10-20T10:00:00Z", "2026-10-20T11:00:00Z");
    trip(centro, praia, "2026-10-31T23:00:00Z", "2026-11-01T01:00:00Z");
    trip(praia, centro, "2026-11-05T10:00:00Z", "2026-11-05T11:00:00Z");
    trip(centro, praia, "2026-12-02T10:00:00Z", "2026-12-02T11:00:00Z");
    trip(praia, centro, "2026-12-09T10:00:00Z", "2026-12-09T11:00:00Z");
    var failed =
        TestRows.tripInUse(jdbc, passId, bike, centro, Instant.parse("2026-11-20T10:00:00Z"));
    jdbc.update(
        "update trip set status = 'FAILED', started_at = null,"
            + " failed_at = requested_at + interval '30 seconds' where id = ?",
        failed);
    TestRows.endedTrip(
        jdbc,
        passId,
        other,
        praia,
        centro,
        Instant.parse("2026-09-10T10:00:00Z"),
        Instant.parse("2026-09-10T11:00:00Z"));
    TestRows.tripInUse(jdbc, passId, other, centro, Instant.parse("2026-11-30T23:00:00Z"));

    assertThat(trips.findStartedTripsAround(FROM, TO))
        .containsExactly(
            new StartedTrip(
                other,
                praia,
                Instant.parse("2026-09-10T10:00:00Z"),
                centro,
                Instant.parse("2026-09-10T11:00:00Z")),
            new StartedTrip(
                bike,
                praia,
                Instant.parse("2026-10-20T10:00:00Z"),
                centro,
                Instant.parse("2026-10-20T11:00:00Z")),
            new StartedTrip(
                bike,
                centro,
                Instant.parse("2026-10-31T23:00:00Z"),
                praia,
                Instant.parse("2026-11-01T01:00:00Z")),
            new StartedTrip(
                bike,
                praia,
                Instant.parse("2026-11-05T10:00:00Z"),
                centro,
                Instant.parse("2026-11-05T11:00:00Z")),
            new StartedTrip(other, centro, Instant.parse("2026-11-30T23:00:00Z"), null, null),
            new StartedTrip(
                bike,
                centro,
                Instant.parse("2026-12-02T10:00:00Z"),
                praia,
                Instant.parse("2026-12-02T11:00:00Z")));
  }
}
