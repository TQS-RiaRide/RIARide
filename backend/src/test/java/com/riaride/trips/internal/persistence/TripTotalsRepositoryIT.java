package com.riaride.trips.internal.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.riaride.TestRows;
import com.riaride.TestcontainersConfiguration;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

// Integration test (Failsafe): the trips ended in a period, per end hub, for the service KPIs
// (RIA-122). A trip counts in the period it ended in; its ride time before the period is cut off.
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(TestcontainersConfiguration.class)
@Requirement("RIA-122")
class TripTotalsRepositoryIT {

  private static final Instant FROM = Instant.parse("2026-09-30T23:00:00Z");
  private static final Instant TO = Instant.parse("2026-11-01T00:00:00Z");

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

  private void trip(UUID endHub, String startedAt, String endedAt) {
    TestRows.endedTrip(
        jdbc, passId, bike, endHub, Instant.parse(startedAt), Instant.parse(endedAt));
  }

  @Test
  void shouldAddTheTripsAndRideTimeOfEachEndHub() {
    trip(centro, "2026-10-05T10:00:00Z", "2026-10-05T11:00:00Z");
    trip(centro, "2026-10-06T10:00:00Z", "2026-10-06T10:30:00Z");
    trip(praia, "2026-10-07T10:00:00Z", "2026-10-07T12:00:00Z");

    var totals = trips.totalsOfTripsEndedBetween(FROM, TO);

    assertThat(totals)
        .extracting(
            EndedTripTotals::getHubId, EndedTripTotals::getTrips, EndedTripTotals::getRideSeconds)
        .containsExactlyInAnyOrder(
            org.assertj.core.groups.Tuple.tuple(centro, 2L, 5400L),
            org.assertj.core.groups.Tuple.tuple(praia, 1L, 7200L));
  }

  @Test
  void shouldCutTheRideTimeBeforeThePeriodOfATripThatEndedInIt() {
    trip(centro, "2026-09-30T22:00:00Z", "2026-10-01T00:00:00Z");

    var totals = trips.totalsOfTripsEndedBetween(FROM, TO);

    assertThat(totals)
        .singleElement()
        .satisfies(total -> {
          assertThat(total.getTrips()).isEqualTo(1L);
          assertThat(total.getRideSeconds()).isEqualTo(3600L);
        });
  }

  @Test
  void shouldLeaveOutTripsThatEndedOutsideThePeriod() {
    trip(centro, "2026-09-30T21:00:00Z", "2026-09-30T22:59:59Z");
    trip(centro, "2026-10-31T23:00:00Z", "2026-11-01T00:00:00Z");

    assertThat(trips.totalsOfTripsEndedBetween(FROM, TO)).isEmpty();
  }
}
