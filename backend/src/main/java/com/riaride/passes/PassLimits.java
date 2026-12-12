package com.riaride.passes;

import java.time.Instant;

/**
 * When a pass stops covering a trip (RIA-88): its expiry (BR8) and the end of the stay (BR9).
 *
 * <p>A pass never lasts past the stay (RIA-87), so a pass without an expiry of its own ends with
 * it.
 *
 * @param expiresAt when the pass expires; {@code null} is replaced by {@code stayEndsAt}
 * @param stayEndsAt when the guest's stay ends; never {@code null}
 */
public record PassLimits(Instant expiresAt, Instant stayEndsAt) {

  /**
   * Validates the limits and makes a missing expiry the end of the stay.
   *
   * @throws IllegalArgumentException if {@code stayEndsAt} is {@code null}
   */
  public PassLimits {
    if (stayEndsAt == null) {
      throw new IllegalArgumentException("A pass ends no later than the stay");
    }
    if (expiresAt == null) {
      expiresAt = stayEndsAt;
    }
  }
}
