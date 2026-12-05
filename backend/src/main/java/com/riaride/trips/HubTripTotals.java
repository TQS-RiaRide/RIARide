package com.riaride.trips;

import java.time.Duration;
import java.util.UUID;

// The trips that ended at a hub in a period, and their ride time inside it (RIA-122).
public record HubTripTotals(UUID hubId, long trips, Duration rideTime) {}
