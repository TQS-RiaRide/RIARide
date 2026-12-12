package com.riaride.trips.internal.persistence;

import java.util.UUID;

/** How many trips started at a hub in a period, and their trip time, in seconds (RIA-122). */
public interface StartedTripTotals {

  /** Returns the hub the trips started at. */
  UUID getHubId();

  /** Returns how many trips started there. */
  long getTrips();

  /** Returns their total trip time, in seconds; a trip still in use adds none. */
  long getTripSeconds();
}
