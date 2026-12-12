package com.riaride.trips;

import java.time.Duration;
import java.util.UUID;

/**
 * The trips that started at a hub in a period, and their trip time (RIA-122).
 *
 * @param hubId the hub the trips started at
 * @param trips how many trips started there in the period
 * @param tripTime the total trip time of those trips; a trip still in use adds none yet
 */
public record HubTripTotals(UUID hubId, long trips, Duration tripTime) {}
