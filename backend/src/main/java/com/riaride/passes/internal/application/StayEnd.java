package com.riaride.passes.internal.application;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;

// A stay ends at the end of its check-out day in Vila Ria (Product Owner decision, RIA-87).
final class StayEnd {

  private StayEnd() {}

  static Instant of(LocalDate checkOut, ZoneId zone) {
    return checkOut.plusDays(1).atStartOfDay(zone).toInstant();
  }
}
