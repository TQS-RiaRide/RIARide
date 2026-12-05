package com.riaride.backoffice.internal.domain;

import static org.assertj.core.api.Assertions.assertThat;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

// Unit test (Surefire): the four service KPIs of one hotel for one month (RIA-122), on small fixed
// datasets with known results. October 2026 has 745 hours in Lisbon, so 2 bikes give 1490 bike
// hours. Availability is the share of bike hours not lost to open maintenance tickets, against a
// 95 % target; time to repair is the mean of the tickets resolved in the month.
@Requirement("RIA-122")
class KpiCalculatorTest {

  private static final ReportingMonth OCTOBER =
      new ReportingMonth(YearMonth.of(2026, 10), ZoneId.of("Europe/Lisbon"));
  private static final Instant OCT_10 = Instant.parse("2026-10-10T00:00:00Z");
  private static final UUID BIKE = UUID.randomUUID();
  private static final UUID OTHER_BIKE = UUID.randomUUID();

  private final KpiCalculator calculator = new KpiCalculator(new BigDecimal("95"));

  private static Downtime ticket(UUID bike, Instant openedAt, Instant resolvedAt) {
    return new Downtime(bike, openedAt, resolvedAt);
  }

  private static HotelActivity bikesWithTickets(int bikes, Downtime... tickets) {
    return new HotelActivity(bikes, 0, Duration.ZERO, List.of(tickets));
  }

  @Test
  void shouldComputeTheFourIndicatorsOfAMonth() {
    HotelActivity activity =
        new HotelActivity(
            2,
            62,
            Duration.ofHours(62),
            List.of(ticket(BIKE, OCT_10, OCT_10.plus(Duration.ofHours(72)))));

    HotelKpis kpis = calculator.calculate(OCTOBER, activity);

    assertThat(kpis.utilizationPct()).isEqualByComparingTo("4.2");
    assertThat(kpis.availabilityPct()).isEqualByComparingTo("95.2");
    assertThat(kpis.belowSla()).isFalse();
    assertThat(kpis.tripsPerDay()).isEqualByComparingTo("2.0");
    assertThat(kpis.avgHoursToRepair()).isEqualByComparingTo("72.0");
  }

  @Test
  void shouldGiveZeroUsageAndFullAvailabilityForAQuietMonth() {
    HotelKpis kpis = calculator.calculate(OCTOBER, bikesWithTickets(2));

    assertThat(kpis.utilizationPct()).isEqualByComparingTo("0");
    assertThat(kpis.availabilityPct()).isEqualByComparingTo("100");
    assertThat(kpis.belowSla()).isFalse();
    assertThat(kpis.tripsPerDay()).isEqualByComparingTo("0");
    assertThat(kpis.avgHoursToRepair()).isEqualByComparingTo("0");
  }

  @Test
  void shouldGiveZeroAndNoSlaBreachForAHotelWithNoBikes() {
    HotelKpis kpis = calculator.calculate(OCTOBER, bikesWithTickets(0));

    assertThat(kpis.utilizationPct()).isEqualByComparingTo("0");
    assertThat(kpis.availabilityPct()).isEqualByComparingTo("0");
    assertThat(kpis.belowSla()).isFalse();
  }

  @Test
  void shouldCountOnlyTheDowntimeInsideTheMonthButTheWholeRepairTime() {
    Instant beforeOctober = Instant.parse("2026-09-30T22:00:00Z");
    Downtime ticket = ticket(BIKE, beforeOctober, Instant.parse("2026-10-01T23:00:00Z"));

    HotelKpis kpis = calculator.calculate(OCTOBER, bikesWithTickets(1, ticket));

    // 24 of the ticket's 25 hours fall in October: 1 - 24 / 745.
    assertThat(kpis.availabilityPct()).isEqualByComparingTo("96.8");
    assertThat(kpis.avgHoursToRepair()).isEqualByComparingTo("25.0");
  }

  @Test
  void shouldCountATicketStillOpenAtTheEndOfTheMonthAsDowntimeButNotAsARepair() {
    Downtime open = ticket(BIKE, Instant.parse("2026-10-31T00:00:00Z"), null);

    HotelKpis kpis = calculator.calculate(OCTOBER, bikesWithTickets(1, open));

    assertThat(kpis.availabilityPct()).isEqualByComparingTo("96.8");
    assertThat(kpis.avgHoursToRepair()).isEqualByComparingTo("0");
  }

  @Test
  void shouldNotCountARepairResolvedAfterTheMonth() {
    Downtime resolvedInNovember =
        ticket(BIKE, Instant.parse("2026-10-31T00:00:00Z"), Instant.parse("2026-11-02T00:00:00Z"));

    HotelKpis kpis = calculator.calculate(OCTOBER, bikesWithTickets(1, resolvedInNovember));

    assertThat(kpis.availabilityPct()).isEqualByComparingTo("96.8");
    assertThat(kpis.avgHoursToRepair()).isEqualByComparingTo("0");
  }

  @Test
  void shouldNotCountTheSameHourTwiceWhenTicketsOfOneBikeOverlap() {
    Downtime first = ticket(BIKE, OCT_10, OCT_10.plus(Duration.ofHours(48)));
    Downtime second =
        ticket(BIKE, OCT_10.plus(Duration.ofHours(24)), OCT_10.plus(Duration.ofHours(72)));

    HotelKpis kpis = calculator.calculate(OCTOBER, bikesWithTickets(1, first, second));

    // 72 hours out of service, not 96: 1 - 72 / 745.
    assertThat(kpis.availabilityPct()).isEqualByComparingTo("90.3");
  }

  @Test
  void shouldAddTheDowntimeOfDifferentBikes() {
    Downtime first = ticket(BIKE, OCT_10, OCT_10.plus(Duration.ofHours(48)));
    Downtime second = ticket(OTHER_BIKE, OCT_10, OCT_10.plus(Duration.ofHours(48)));

    HotelKpis kpis = calculator.calculate(OCTOBER, bikesWithTickets(2, first, second));

    // 96 of 1490 bike hours.
    assertThat(kpis.availabilityPct()).isEqualByComparingTo("93.6");
  }

  @Test
  void shouldNotBeBelowTheSlaExactlyAtTheTarget() {
    // 37.25 hours are 5 % of 745.
    Downtime ticket = ticket(BIKE, OCT_10, OCT_10.plus(Duration.ofMinutes(37 * 60 + 15)));

    HotelKpis kpis = calculator.calculate(OCTOBER, bikesWithTickets(1, ticket));

    assertThat(kpis.availabilityPct()).isEqualByComparingTo("95.0");
    assertThat(kpis.belowSla()).isFalse();
  }

  @Test
  void shouldBeBelowTheSlaOneMinuteUnderTheTarget() {
    Downtime ticket = ticket(BIKE, OCT_10, OCT_10.plus(Duration.ofMinutes(37 * 60 + 16)));

    HotelKpis kpis = calculator.calculate(OCTOBER, bikesWithTickets(1, ticket));

    assertThat(kpis.belowSla()).isTrue();
  }

  @Test
  void shouldAverageTheRepairTimesOfTheMonth() {
    Downtime tenHours = ticket(BIKE, OCT_10, OCT_10.plus(Duration.ofHours(10)));
    Downtime twentyHours = ticket(OTHER_BIKE, OCT_10, OCT_10.plus(Duration.ofHours(20)));

    HotelKpis kpis = calculator.calculate(OCTOBER, bikesWithTickets(2, tenHours, twentyHours));

    assertThat(kpis.avgHoursToRepair()).isEqualByComparingTo("15.0");
  }

  @Test
  void shouldRoundTripsPerDayToOneDecimalHalfUp() {
    // 50 trips in 31 days: 1.6129...
    HotelActivity activity = new HotelActivity(2, 50, Duration.ofHours(50), List.of());

    HotelKpis kpis = calculator.calculate(OCTOBER, activity);

    assertThat(kpis.tripsPerDay()).isEqualByComparingTo("1.6");
  }
}
