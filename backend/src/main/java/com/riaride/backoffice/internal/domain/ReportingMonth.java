package com.riaride.backoffice.internal.domain;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.Objects;

/**
 * The calendar month the KPIs cover (RIA-122), from its first midnight to the next month's, in the
 * given zone. Its length follows the clock changes: October has 745 hours in Lisbon.
 *
 * @param month the calendar month
 * @param zone the zone whose midnights bound the month
 */
public record ReportingMonth(YearMonth month, ZoneId zone) {

  /**
   * Checks that the month and zone are given.
   *
   * @throws NullPointerException if month or zone is {@code null}
   */
  public ReportingMonth {
    Objects.requireNonNull(month, "month");
    Objects.requireNonNull(zone, "zone");
  }

  /**
   * Returns the month before the clock's current one, in the clock's zone: what a manager sees by
   * default.
   *
   * @param clock the clock giving the current month and the zone
   * @return the previous month
   */
  public static ReportingMonth previous(Clock clock) {
    return new ReportingMonth(YearMonth.now(clock).minusMonths(1), clock.getZone());
  }

  /** Returns the start of the month: its first midnight in the zone, inclusive. */
  public Instant from() {
    return month.atDay(1).atStartOfDay(zone).toInstant();
  }

  /** Returns the end of the month: the next month's first midnight in the zone, exclusive. */
  public Instant to() {
    return month.plusMonths(1).atDay(1).atStartOfDay(zone).toInstant();
  }

  /** Returns the month's real length, which follows the zone's clock changes. */
  public Duration length() {
    return Duration.between(from(), to());
  }

  /** Returns the number of calendar days in the month. */
  public int days() {
    return month.lengthOfMonth();
  }

  /**
   * Tells whether the month has ended at an instant, so its KPIs no longer change.
   *
   * @param instant the instant to check
   * @return true from the next month's first midnight on
   */
  public boolean isOverAt(Instant instant) {
    return !instant.isBefore(to());
  }
}
