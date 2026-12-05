package com.riaride.backoffice.internal.domain;

import java.time.Duration;
import java.util.List;
import java.util.Objects;

// What happened at one hotel in a month (RIA-122): its bikes, the trips that ended at its hubs with
// their ride time inside the month, and the tickets of its bikes that overlap the month.
public record HotelActivity(int bikes, long trips, Duration rideTime, List<Downtime> tickets) {

  public HotelActivity {
    if (bikes < 0 || trips < 0) {
      throw new IllegalArgumentException("bikes and trips cannot be negative");
    }
    Objects.requireNonNull(rideTime, "rideTime");
    tickets = List.copyOf(tickets);
  }
}
