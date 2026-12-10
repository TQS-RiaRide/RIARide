package com.riaride.backoffice.internal.domain;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Objects;

/**
 * What happened at one hotel in a month (RIA-122): when each bike of its fleet was registered, the
 * trips that started at its hubs with their trip time, and the tickets of its bikes closed in the
 * month.
 *
 * @param bikesRegisteredAt when each bike of the hotel's fleet was registered
 * @param trips the number of trips that started at the hotel's hubs
 * @param tripTime the total time of those trips
 * @param tickets the tickets of the hotel's bikes closed in the month
 */
public record HotelActivity(
    List<Instant> bikesRegisteredAt, long trips, Duration tripTime, List<ClosedTicket> tickets) {

  /**
   * Checks the activity and copies its lists into unmodifiable ones.
   *
   * @throws IllegalArgumentException if trips is negative
   * @throws NullPointerException if tripTime, a list or a list element is {@code null}
   */
  public HotelActivity {
    if (trips < 0) {
      throw new IllegalArgumentException("trips cannot be negative");
    }
    Objects.requireNonNull(tripTime, "tripTime");
    bikesRegisteredAt = List.copyOf(bikesRegisteredAt);
    tickets = List.copyOf(tickets);
  }
}
