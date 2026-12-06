package com.riaride.trips.internal.persistence;

import java.util.UUID;

// How many trips started at a hub in a period, and their trip time, in seconds (RIA-122).
public interface StartedTripTotals {

  UUID getHubId();

  long getTrips();

  long getTripSeconds();
}
