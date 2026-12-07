package com.riaride.backoffice.internal.domain;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.Objects;

// The calendar month the KPIs cover (RIA-122), from its first midnight to the next month's, in the
// given zone. Its length follows the clock changes: October has 745 hours in Lisbon.
public record ReportingMonth(YearMonth month, ZoneId zone) {

  public ReportingMonth {
    Objects.requireNonNull(month, "month");
    Objects.requireNonNull(zone, "zone");
  }

  // The month before the clock's current one, in the clock's zone: what a manager sees by default.
  public static ReportingMonth previous(Clock clock) {
    return new ReportingMonth(YearMonth.now(clock).minusMonths(1), clock.getZone());
  }

  public Instant from() {
    return month.atDay(1).atStartOfDay(zone).toInstant();
  }

  public Instant to() {
    return month.plusMonths(1).atDay(1).atStartOfDay(zone).toInstant();
  }

  public Duration length() {
    return Duration.between(from(), to());
  }

  public int days() {
    return month.lengthOfMonth();
  }

  // True once the month has ended, so its KPIs no longer change.
  public boolean isOverAt(Instant instant) {
    return !instant.isBefore(to());
  }
}
