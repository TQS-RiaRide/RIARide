package com.riaride.fleet;

import java.util.UUID;

// A hub with the bikes docked there now and how full it is (RIA-120). hotelName is null for a
// tourist spot.
public record HubOccupancyView(
    UUID hubId,
    String name,
    String hotelName,
    int capacity,
    int dockedBikes,
    HubOccupancyLevel level) {

  public int freeSlots() {
    return Math.max(0, capacity - dockedBikes);
  }
}
