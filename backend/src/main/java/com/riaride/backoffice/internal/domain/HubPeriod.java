package com.riaride.backoffice.internal.domain;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

/**
 * A time a bike spent at a hub, from inclusive to exclusive (RIA-1130).
 *
 * @param hubId the hub
 * @param from when the bike was there from
 * @param to when it left, exclusive
 */
public record HubPeriod(UUID hubId, Instant from, Instant to) {

  /** Returns how long the bike was at the hub. */
  public Duration duration() {
    return Duration.between(from, to);
  }
}
