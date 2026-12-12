package com.riaride.backoffice.internal.domain;

import java.time.Duration;
import java.util.List;
import java.util.Objects;

/**
 * What happened at one hotel in a month (RIA-122): the time its bikes spent at its hubs, the trips
 * that started at its hubs with their trip time, and the tickets closed in the month of the bikes
 * that were at its hubs when the tickets were opened (RIA-1130).
 *
 * @param fleetTime the time bikes of the fleet spent at the hotel's hubs in the month
 * @param trips the number of trips that started at the hotel's hubs
 * @param tripTime the total time of those trips
 * @param tickets the tickets of the hotel's bikes closed in the month
 */
public record HotelActivity(
    Duration fleetTime, long trips, Duration tripTime, List<ClosedTicket> tickets) {

  /**
   * Checks the activity and copies its lists into unmodifiable ones.
   *
   * @throws IllegalArgumentException if trips or the fleet time is negative
   * @throws NullPointerException if a time, the list or a list element is {@code null}
   */
  public HotelActivity {
    if (trips < 0) {
      throw new IllegalArgumentException("trips cannot be negative");
    }
    Objects.requireNonNull(fleetTime, "fleetTime");
    if (fleetTime.isNegative()) {
      throw new IllegalArgumentException("fleetTime cannot be negative");
    }
    Objects.requireNonNull(tripTime, "tripTime");
    tickets = List.copyOf(tickets);
  }
}
