package com.riaride.backoffice.internal.domain;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * A trip a bike made, as a move from one hub to another (RIA-1130).
 *
 * @param fromHubId the hub the trip started at
 * @param startedAt when it started
 * @param toHubId the hub it ended at, or null while it is in use
 * @param endedAt when it ended, or null while it is in use
 */
public record BikeTrip(UUID fromHubId, Instant startedAt, UUID toHubId, Instant endedAt) {

  /**
   * Checks the trip.
   *
   * @throws NullPointerException if the start hub or start time is {@code null}
   */
  public BikeTrip {
    Objects.requireNonNull(fromHubId, "fromHubId");
    Objects.requireNonNull(startedAt, "startedAt");
  }

  boolean isInUseAt(Instant time) {
    return !startedAt.isAfter(time) && (endedAt == null || endedAt.isAfter(time));
  }
}
