package com.riaride.backoffice.internal.domain;

import static org.assertj.core.api.Assertions.assertThat;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

// Unit test (Surefire): where a bike was during a month, for the service KPIs (RIA-122). Its time
// and its tickets count for the hub it was at then, not the one it is at now, so a closed month
// never changes (Product Owner decision, RIA-1130). A bike moves only when a trip ends; while it
// is ridden it still counts for the hub it left from, as its trip does.
@Requirement("RIA-122")
class BikeWhereaboutsTest {

  private static final Instant NOV_1 = Instant.parse("2026-11-01T00:00:00Z");
  private static final Instant DEC_1 = Instant.parse("2026-12-01T00:00:00Z");
  private static final Instant REGISTERED = Instant.parse("2026-10-15T00:00:00Z");
  private static final UUID CENTRO_HUB = UUID.randomUUID();
  private static final UUID PRAIA_HUB = UUID.randomUUID();

  private static Instant at(String instant) {
    return Instant.parse(instant);
  }

  @Test
  void shouldKeepABikeThatNeverMovedAtItsHubForTheWholeMonth() {
    var bike = new BikeWhereabouts(REGISTERED, CENTRO_HUB, List.of());

    assertThat(bike.periodsBetween(NOV_1, DEC_1))
        .containsExactly(new HubPeriod(CENTRO_HUB, NOV_1, DEC_1));
  }

  @Test
  void shouldCountABikeRegisteredDuringTheMonthOnlyFromThen() {
    var midMonth = at("2026-11-16T00:00:00Z");
    var bike = new BikeWhereabouts(midMonth, CENTRO_HUB, List.of());

    assertThat(bike.periodsBetween(NOV_1, DEC_1))
        .containsExactly(new HubPeriod(CENTRO_HUB, midMonth, DEC_1));
  }

  @Test
  void shouldNotCountABikeRegisteredAfterTheMonth() {
    var bike = new BikeWhereabouts(at("2026-12-01T10:00:00Z"), CENTRO_HUB, List.of());

    assertThat(bike.periodsBetween(NOV_1, DEC_1)).isEmpty();
  }

  @Test
  void shouldMoveTheBikeToTheHubItsTripEndedAt() {
    var tripEnd = at("2026-11-10T12:00:00Z");
    var trip = new BikeTrip(CENTRO_HUB, at("2026-11-10T10:00:00Z"), PRAIA_HUB, tripEnd);
    var bike = new BikeWhereabouts(REGISTERED, PRAIA_HUB, List.of(trip));

    assertThat(bike.periodsBetween(NOV_1, DEC_1))
        .containsExactly(
            new HubPeriod(CENTRO_HUB, NOV_1, tripEnd), new HubPeriod(PRAIA_HUB, tripEnd, DEC_1));
  }

  // The bug: the bike was ridden to another hotel's hub in December, after the month closed.
  @Test
  void shouldKeepAClosedMonthAtTheHubTheBikeWasAtWhenItMovesLater() {
    var december =
        new BikeTrip(CENTRO_HUB, at("2026-12-02T10:00:00Z"), PRAIA_HUB, at("2026-12-02T11:00:00Z"));
    var bike = new BikeWhereabouts(REGISTERED, PRAIA_HUB, List.of(december));

    assertThat(bike.periodsBetween(NOV_1, DEC_1))
        .containsExactly(new HubPeriod(CENTRO_HUB, NOV_1, DEC_1));
  }

  // Ridden when the month ended and still now: no hub today, but its month is at the hub it left.
  @Test
  void shouldCountABikeInUseAtTheHubItLeftFrom() {
    var ridden = new BikeTrip(CENTRO_HUB, at("2026-11-30T22:00:00Z"), null, null);
    var bike = new BikeWhereabouts(REGISTERED, null, List.of(ridden));

    assertThat(bike.periodsBetween(NOV_1, DEC_1))
        .containsExactly(new HubPeriod(CENTRO_HUB, NOV_1, DEC_1));
  }

  @Test
  void shouldFollowTheBikeAcrossSeveralTripsInTheOrderTheyStarted() {
    var back =
        new BikeTrip(PRAIA_HUB, at("2026-11-20T09:00:00Z"), CENTRO_HUB, at("2026-11-20T10:00:00Z"));
    var there =
        new BikeTrip(CENTRO_HUB, at("2026-11-10T10:00:00Z"), PRAIA_HUB, at("2026-11-10T12:00:00Z"));
    var bike = new BikeWhereabouts(REGISTERED, CENTRO_HUB, List.of(back, there));

    assertThat(bike.periodsBetween(NOV_1, DEC_1))
        .containsExactly(
            new HubPeriod(CENTRO_HUB, NOV_1, at("2026-11-10T12:00:00Z")),
            new HubPeriod(PRAIA_HUB, at("2026-11-10T12:00:00Z"), at("2026-11-20T10:00:00Z")),
            new HubPeriod(CENTRO_HUB, at("2026-11-20T10:00:00Z"), DEC_1));
  }

  // A ticket counts for the hub the bike was at when the ticket was opened.
  @Test
  void shouldSayWhichHubTheBikeWasAtAtAGivenTime() {
    var tripEnd = at("2026-11-10T12:00:00Z");
    var trip = new BikeTrip(CENTRO_HUB, at("2026-11-10T10:00:00Z"), PRAIA_HUB, tripEnd);
    var bike = new BikeWhereabouts(REGISTERED, PRAIA_HUB, List.of(trip));

    assertThat(bike.hubAt(at("2026-11-05T09:00:00Z"))).contains(CENTRO_HUB);
    assertThat(bike.hubAt(at("2026-11-10T11:00:00Z"))).contains(CENTRO_HUB);
    assertThat(bike.hubAt(tripEnd)).contains(PRAIA_HUB);
  }
}
