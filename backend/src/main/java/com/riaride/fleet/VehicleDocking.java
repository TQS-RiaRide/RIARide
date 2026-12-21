package com.riaride.fleet;

import java.util.UUID;

/**
 * Public API of the fleet module for the trips module (RIA-55). Joins the caller's transaction.
 *
 * <p>The vehicle row is locked before the hub row: telemetry locks the vehicle before the trip, so
 * a trip end that locked them the other way round could deadlock with a reading of the same bike.
 * The hub lock makes two trip ends at the same hub check its free slots one after the other (BR10).
 */
public interface VehicleDocking {

  /**
   * Docks the bike in use at the hub and makes it available again.
   *
   * <p>None of the exceptions changes the bike.
   *
   * @throws IllegalStateException when no bike has this id; the trips module passes the bike of a
   *     trip, which always exists, so this is a broken invariant, not a refusal
   * @throws VehicleNotInUseException when the bike is no longer in use (a concurrent end docked it
   *     first)
   * @throws UnknownHubException when no hub has this id
   * @throws HubWithoutFreeSlotException when every slot of the hub is taken; it carries the nearest
   *     hubs that have a free slot (BR10)
   */
  void dock(UUID vehicleId, UUID hubId);
}
