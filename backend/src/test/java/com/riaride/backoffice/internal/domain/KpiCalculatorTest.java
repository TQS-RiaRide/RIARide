package com.riaride.backoffice.internal.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.time.Duration;
import java.time.Instant;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.Test;

// Unit test (Surefire): the four service KPIs of one hotel for one month (RIA-122), with the
// definitions of the Product Owner (RIA-127), on small fixed datasets with known results.
// November 2026 has 720 hours and 30 days in Lisbon.
@Requirement("RIA-122")
class KpiCalculatorTest {

  private static final ZoneId LISBON = ZoneId.of("Europe/Lisbon");
  private static final ReportingMonth NOVEMBER = new ReportingMonth(YearMonth.of(2026, 11), LISBON);
  private static final Instant BEFORE_NOVEMBER = Instant.parse("2026-10-15T00:00:00Z");
  private static final Instant NOV_3 = Instant.parse("2026-11-03T09:00:00Z");
  private static final Duration SLA = Duration.ofHours(24);

  private final KpiCalculator calculator = new KpiCalculator();

  private static List<Instant> bikesSince(Instant registeredAt, int bikes) {
    return Collections.nCopies(bikes, registeredAt);
  }

  // A ticket repaired after the given time, with the 24-hour deadline every ticket gets.
  private static ClosedTicket repairedAfter(Instant openedAt, Duration repair) {
    return new ClosedTicket(openedAt, openedAt.plus(repair), openedAt.plus(SLA));
  }

  private static HotelActivity tickets(ClosedTicket... tickets) {
    return new HotelActivity(bikesSince(BEFORE_NOVEMBER, 3), 0, Duration.ZERO, List.of(tickets));
  }

  @Test
  void shouldComputeTheFourIndicatorsOfTheProductOwnersExample() {
    HotelActivity activity =
        new HotelActivity(
            bikesSince(BEFORE_NOVEMBER, 3),
            72,
            Duration.ofHours(72 * 3),
            List.of(
                repairedAfter(NOV_3, Duration.ofHours(2)),
                repairedAfter(NOV_3.plus(Duration.ofDays(7)), Duration.ofHours(4)),
                repairedAfter(NOV_3.plus(Duration.ofDays(14)), Duration.ofHours(6)),
                repairedAfter(NOV_3.plus(Duration.ofDays(21)), Duration.ofHours(30))));

    HotelKpis kpis = calculator.calculate(NOVEMBER, activity);

    // 216 trip hours of 3 x 720 fleet hours; 3 of 4 tickets on time; 72 trips in 30 days;
    // (2 + 4 + 6 + 30) / 4 hours.
    assertThat(kpis.trips()).isEqualTo(72);
    assertThat(kpis.utilizationPct()).isEqualByComparingTo("10.0");
    assertThat(kpis.availabilityPct()).isEqualByComparingTo("75.0");
    assertThat(kpis.tripsPerDay()).isEqualByComparingTo("2.4");
    assertThat(kpis.avgHoursToRepair()).isEqualByComparingTo("10.5");
  }

  @Test
  void shouldGiveZeroForAMonthWithNoTripsAndNoTickets() {
    HotelKpis kpis = calculator.calculate(NOVEMBER, tickets());

    assertThat(kpis.trips()).isZero();
    assertThat(kpis.utilizationPct()).isEqualByComparingTo("0.0");
    assertThat(kpis.tripsPerDay()).isEqualByComparingTo("0.0");
    assertThat(kpis.avgHoursToRepair()).isEqualByComparingTo("0.0");
  }

  // No ticket closed in the month means none missed its deadline (Product Owner, RIA-1131).
  @Test
  void shouldGiveFullAvailabilityAgainstTheSlaForAMonthWithNoClosedTickets() {
    HotelKpis kpis = calculator.calculate(NOVEMBER, tickets());

    assertThat(kpis.availabilityPct()).isEqualByComparingTo("100.0");
  }

  @Test
  void shouldGiveZeroUtilizationForAHotelWithNoBikesInTheFleet() {
    HotelActivity activity = new HotelActivity(List.of(), 3, Duration.ofHours(6), List.of());

    HotelKpis kpis = calculator.calculate(NOVEMBER, activity);

    assertThat(kpis.utilizationPct()).isEqualByComparingTo("0.0");
    assertThat(kpis.tripsPerDay()).isEqualByComparingTo("0.1");
  }

  @Test
  void shouldCountABikeRegisteredDuringTheMonthOnlyFromThen() {
    // 16 November 00:00 in Lisbon (UTC in winter): 360 of the month's 720 hours.
    Instant midMonth = Instant.parse("2026-11-16T00:00:00Z");
    HotelActivity activity =
        new HotelActivity(bikesSince(midMonth, 1), 1, Duration.ofHours(36), List.of());

    HotelKpis kpis = calculator.calculate(NOVEMBER, activity);

    assertThat(kpis.utilizationPct()).isEqualByComparingTo("10.0");
  }

  @Test
  void shouldNotCountABikeRegisteredAfterTheMonth() {
    Instant december = Instant.parse("2026-12-01T10:00:00Z");
    HotelActivity activity =
        new HotelActivity(List.of(BEFORE_NOVEMBER, december), 1, Duration.ofHours(72), List.of());

    HotelKpis kpis = calculator.calculate(NOVEMBER, activity);

    // 72 of one bike's 720 hours.
    assertThat(kpis.utilizationPct()).isEqualByComparingTo("10.0");
  }

  // A ticket is out of SLA from the exact moment of its deadline (RIA-95, Product Owner
  // decision), as MaintenanceTicket.close and SlaBreachJob mark it.
  @Requirement("RIA-95")
  @Test
  void shouldCountATicketClosedExactlyAtItsDeadlineAsLate() {
    HotelKpis kpis = calculator.calculate(NOVEMBER, tickets(repairedAfter(NOV_3, SLA)));

    assertThat(kpis.availabilityPct()).isEqualByComparingTo("0.0");
    assertThat(kpis.avgHoursToRepair()).isEqualByComparingTo("24.0");
  }

  @Requirement("RIA-95")
  @Test
  void shouldCountATicketClosedOneMicrosecondBeforeItsDeadlineAsOnTime() {
    HotelKpis kpis =
        calculator.calculate(
            NOVEMBER, tickets(repairedAfter(NOV_3, SLA.minus(Duration.ofNanos(1_000)))));

    assertThat(kpis.availabilityPct()).isEqualByComparingTo("100.0");
  }

  @Test
  void shouldCountATicketClosedOneSecondAfterItsDeadlineAsLate() {
    HotelKpis kpis =
        calculator.calculate(
            NOVEMBER, tickets(repairedAfter(NOV_3, SLA.plus(Duration.ofSeconds(1)))));

    assertThat(kpis.availabilityPct()).isEqualByComparingTo("0.0");
  }

  @Test
  void shouldRoundToOneDecimalHalfUp() {
    // 50 trips in 30 days: 1.666...; 2 of 3 tickets on time: 66.666...
    HotelActivity activity =
        new HotelActivity(
            bikesSince(BEFORE_NOVEMBER, 3),
            50,
            Duration.ofHours(50),
            List.of(
                repairedAfter(NOV_3, Duration.ofHours(1)),
                repairedAfter(NOV_3, Duration.ofHours(1)),
                repairedAfter(NOV_3, Duration.ofHours(25))));

    HotelKpis kpis = calculator.calculate(NOVEMBER, activity);

    assertThat(kpis.tripsPerDay()).isEqualByComparingTo("1.7");
    assertThat(kpis.availabilityPct()).isEqualByComparingTo("66.7");
    assertThat(kpis.avgHoursToRepair()).isEqualByComparingTo("9.0");
  }

  @Test
  void shouldRefuseATicketClosedBeforeItOpened() {
    assertThatThrownBy(() -> new ClosedTicket(NOV_3, NOV_3.minusSeconds(1), NOV_3.plus(SLA)))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void shouldRefuseANegativeTripCount() {
    assertThatThrownBy(() -> new HotelActivity(List.of(), -1, Duration.ZERO, List.of()))
        .isInstanceOf(IllegalArgumentException.class);
  }
}
