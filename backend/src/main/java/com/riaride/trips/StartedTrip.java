package com.riaride.trips;

import java.time.Instant;
import java.util.UUID;

/**
 * A trip that started, as a move of its bike from one hub to another (RIA-1130).
 *
 * @param vehicleId the bike ridden
 * @param startHubId the hub the trip started at
 * @param startedAt when the unlock was confirmed
 * @param endHubId the hub the trip ended at, or null while it is in use
 * @param endedAt when it ended, or null while it is in use
 */
public record StartedTrip(
    UUID vehicleId, UUID startHubId, Instant startedAt, UUID endHubId, Instant endedAt) {}
