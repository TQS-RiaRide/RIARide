package com.riaride.fleet;

import java.util.List;

/**
 * Thrown when every slot of the hub is taken, so a trip cannot end there (BR10).
 *
 * <p>Carries the nearest hubs that have a free slot, nearest first; the list is empty when no other
 * hub has one.
 */
public class HubWithoutFreeSlotException extends RuntimeException {

  private final transient List<NearbyHub> nearbyHubs;

  /**
   * Creates the exception with the hubs to suggest instead.
   *
   * @param nearbyHubs the nearest hubs with a free slot, nearest first; copied
   */
  public HubWithoutFreeSlotException(List<NearbyHub> nearbyHubs) {
    super("The hub has no free slot. End the trip at one of the nearby hubs.");
    this.nearbyHubs = List.copyOf(nearbyHubs);
  }

  /** Returns the nearest hubs with a free slot, nearest first, as an unmodifiable list. */
  public List<NearbyHub> nearbyHubs() {
    return nearbyHubs;
  }
}
