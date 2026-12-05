package com.riaride.trips.internal.persistence;

import java.util.UUID;

// How many trips ended at a hub in a period, and their ride time in it, in seconds (RIA-122).
public interface EndedTripTotals {

  UUID getHubId();

  long getTrips();

  long getRideSeconds();
}
