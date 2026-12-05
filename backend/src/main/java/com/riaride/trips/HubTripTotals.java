package com.riaride.trips;

import java.time.Duration;
import java.util.UUID;

// The trips that started at a hub in a period, and their trip time (RIA-122).
public record HubTripTotals(UUID hubId, long trips, Duration tripTime) {}
