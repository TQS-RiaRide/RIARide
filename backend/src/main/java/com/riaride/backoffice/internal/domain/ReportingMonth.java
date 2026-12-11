package com.riaride.backoffice.internal.domain;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.Objects;

/**
 * The calendar month the KPIs cover (RIA-122), from its first midnight to the next month's, in the
 * given zone. Its length follows the clock changes: October has 745 hours in Lisbon. A month that
 * is still running ends at its cut-off instead (RIA-1151).
 *
 * @param month the calendar month
 * @param zone the zone whose midnights bound the month
 * @param cutOff where the figures stop when it comes before the end of the month
 */
public record ReportingMonth(YearMonth month, ZoneId zone, Instant cutOff) {

  /**
   * Checks that the month, zone and cut-off are given.
   *
   * @throws NullPointerException if month, zone or cutOff is {@code null}
   */
  public ReportingMonth {
    Objects.requireNonNull(month, "month");
    Objects.requireNonNull(zone, "zone");
    Objects.requireNonNull(cutOff, "cutOff");
  }

  /**
   * A whole month, with no cut-off.
   *
   * @param month the calendar month
   * @param zone the zone whose midnights bound the month
   */
  public ReportingMonth(YearMonth month, ZoneId zone) {
    this(month, zone, Instant.MAX);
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

  /**
   * Returns the end of the figures, exclusive: the next month's first midnight in the zone, or the
   * cut-off when the month is still running.
   */
  public Instant to() {
    return isRunningAtCutOff() ? cutOff : nextMonthStart();
  }

  /** Returns the time covered, which follows the zone's clock changes. */
  public Duration length() {
    return Duration.between(from(), to());
  }

  /**
   * Returns the number of calendar days covered: all of the month, or the days begun by the
   * cut-off.
   */
  public int days() {
    return isRunningAtCutOff() ? cutOff.atZone(zone).getDayOfMonth() : month.lengthOfMonth();
  }

  /**
   * Returns the month as it stands at an instant: the whole month once it is over, and up to that
   * instant while it is running.
   *
   * @param now an instant at which the month has started
   * @return the month to report
   */
  public ReportingMonth asOf(Instant now) {
    return isOverAt(now) ? this : new ReportingMonth(month, zone, now);
  }

  /**
   * Tells whether the month has begun at an instant, so there is something to report.
   *
   * @param instant the instant to check
   * @return true from the month's first midnight on
   */
  public boolean hasStartedAt(Instant instant) {
    return !instant.isBefore(from());
  }

  /**
   * Tells whether the month has ended at an instant, so its KPIs no longer change.
   *
   * @param instant the instant to check
   * @return true from the next month's first midnight on
   */
  public boolean isOverAt(Instant instant) {
    return !instant.isBefore(nextMonthStart());
  }

  private Instant nextMonthStart() {
    return month.plusMonths(1).atDay(1).atStartOfDay(zone).toInstant();
  }

  private boolean isRunningAtCutOff() {
    return cutOff.isBefore(nextMonthStart());
  }
}
