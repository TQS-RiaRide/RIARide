package com.riaride.backoffice.internal.domain;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Objects;

// What happened at one hotel in a month (RIA-122): when each bike of its fleet was registered, the
// trips that started at its hubs with their trip time, and the tickets of its bikes closed in the
// month.
public record HotelActivity(
    List<Instant> bikesRegisteredAt, long trips, Duration tripTime, List<ClosedTicket> tickets) {

  public HotelActivity {
    if (trips < 0) {
      throw new IllegalArgumentException("trips cannot be negative");
    }
    Objects.requireNonNull(tripTime, "tripTime");
    bikesRegisteredAt = List.copyOf(bikesRegisteredAt);
    tickets = List.copyOf(tickets);
  }
}
