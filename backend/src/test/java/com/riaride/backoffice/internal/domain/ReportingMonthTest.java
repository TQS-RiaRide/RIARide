package com.riaride.backoffice.internal.domain;

import static org.assertj.core.api.Assertions.assertThat;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.YearMonth;
import java.time.ZoneId;
import org.junit.jupiter.api.Test;

// Unit test (Surefire): the KPIs cover a calendar month in Lisbon time (RIA-122), so a month's
// bounds and length follow the clock changes.
@Requirement("RIA-122")
class ReportingMonthTest {

  private static final ZoneId LISBON = ZoneId.of("Europe/Lisbon");

  @Test
  void shouldStartAndEndAtLisbonMidnight() {
    ReportingMonth october = new ReportingMonth(YearMonth.of(2026, 10), LISBON);

    assertThat(october.from()).isEqualTo(Instant.parse("2026-09-30T23:00:00Z"));
    assertThat(october.to()).isEqualTo(Instant.parse("2026-11-01T00:00:00Z"));
  }

  @Test
  void shouldCountTheHourGainedWhenSummerTimeEnds() {
    ReportingMonth october = new ReportingMonth(YearMonth.of(2026, 10), LISBON);

    assertThat(october.length()).isEqualTo(Duration.ofHours(745));
    assertThat(october.days()).isEqualTo(31);
  }

  @Test
  void shouldHaveTwentyEightDaysInFebruary2026() {
    ReportingMonth february = new ReportingMonth(YearMonth.of(2026, 2), LISBON);

    assertThat(february.length()).isEqualTo(Duration.ofHours(672));
    assertThat(february.days()).isEqualTo(28);
  }

  @Test
  void shouldBeTheMonthBeforeTodayInLisbon() {
    Clock clock = Clock.fixed(Instant.parse("2026-11-30T10:00:00Z"), LISBON);

    assertThat(ReportingMonth.previous(clock).month()).isEqualTo(YearMonth.of(2026, 10));
  }

  @Test
  void shouldStillBeSeptemberOnTheLastMinuteOfOctoberInLisbon() {
    Clock clock = Clock.fixed(Instant.parse("2026-10-31T23:59:00Z"), LISBON);

    assertThat(ReportingMonth.previous(clock).month()).isEqualTo(YearMonth.of(2026, 9));
  }

  @Test
  void shouldBeOverOnlyFromTheFirstInstantOfTheNextMonth() {
    ReportingMonth october = new ReportingMonth(YearMonth.of(2026, 10), LISBON);

    assertThat(october.isOverAt(Instant.parse("2026-10-31T23:59:59Z"))).isFalse();
    assertThat(october.isOverAt(Instant.parse("2026-11-01T00:00:00Z"))).isTrue();
  }

  @Test
  @Requirement("RIA-1151")
  void shouldHaveStartedFromItsFirstInstant() {
    ReportingMonth october = new ReportingMonth(YearMonth.of(2026, 10), LISBON);

    assertThat(october.hasStartedAt(Instant.parse("2026-09-30T22:59:59Z"))).isFalse();
    assertThat(october.hasStartedAt(Instant.parse("2026-09-30T23:00:00Z"))).isTrue();
  }

  @Test
  @Requirement("RIA-1151")
  void shouldEndNowWhileTheMonthIsRunning() {
    Instant now = Instant.parse("2026-10-03T09:00:00Z");

    ReportingMonth soFar = new ReportingMonth(YearMonth.of(2026, 10), LISBON).asOf(now);

    assertThat(soFar.to()).isEqualTo(now);
    assertThat(soFar.days()).isEqualTo(3);
    assertThat(soFar.length()).isEqualTo(Duration.ofHours(58));
  }

  @Test
  @Requirement("RIA-1151")
  void shouldCountTheFirstDayFromTheFirstInstantOfTheMonth() {
    ReportingMonth october = new ReportingMonth(YearMonth.of(2026, 10), LISBON);

    assertThat(october.asOf(october.from()).days()).isEqualTo(1);
  }

  @Test
  @Requirement("RIA-1151")
  void shouldKeepTheWholeMonthOnceItIsOver() {
    ReportingMonth october = new ReportingMonth(YearMonth.of(2026, 10), LISBON);

    assertThat(october.asOf(Instant.parse("2026-11-20T00:00:00Z"))).isEqualTo(october);
  }
}
