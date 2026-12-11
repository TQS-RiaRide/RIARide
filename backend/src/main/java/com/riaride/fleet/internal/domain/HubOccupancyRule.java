package com.riaride.fleet.internal.domain;

import com.riaride.fleet.HubOccupancyLevel;

/**
 * BR10, RIA-120: a hub is full when no slot is free, almost empty when at most 20 % of its capacity
 * is docked (the share the frontend used before), and normal otherwise.
 */
public final class HubOccupancyRule {

  private HubOccupancyRule() {}

  /**
   * Classifies a hub's occupancy.
   *
   * @throws IllegalArgumentException if capacity is below 1 or dockedBikes is negative
   */
  public static HubOccupancyLevel classify(long dockedBikes, int capacity) {
    if (capacity < 1 || dockedBikes < 0) {
      throw new IllegalArgumentException(
          "capacity must be at least 1 and docked bikes not negative");
    }
    if (dockedBikes >= capacity) {
      return HubOccupancyLevel.FULL;
    }
    // At most 20 % docked, in integers: docked / capacity <= 1 / 5.
    return dockedBikes * 5 <= capacity ? HubOccupancyLevel.ALMOST_EMPTY : HubOccupancyLevel.NORMAL;
  }
}
