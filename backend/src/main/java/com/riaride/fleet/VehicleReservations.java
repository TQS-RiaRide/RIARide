package com.riaride.fleet;

import java.util.UUID;

/**
 * Public API of the fleet module for the trips module (RIA-54).
 *
 * <p>All calls join the caller's transaction and lock the vehicle row, so two trips cannot take the
 * same bike.
 */
public interface VehicleReservations {

  /**
   * Locks the vehicle row and returns its type so the caller can enforce per-hotel vehicle type
   * rules before reserving (RIA-3823, BR14).
   *
   * @throws VehicleNotFoundException when no vehicle has this code
   */
  VehicleType requireTypeByCode(String vehicleCode);

  /**
   * Locks the vehicle row and returns its type for a held reservation (RIA-3823, BR14).
   *
   * @throws VehicleNotFoundException when no vehicle has this id
   */
  VehicleType requireTypeById(UUID vehicleId);

  /**
   * Reserves an available bike with enough battery (BR12) for a trip that is starting.
   *
   * @return the reserved bike and the hub it was docked at
   * @throws VehicleNotFoundException when no bike has this code
   * @throws VehicleNotBookableException when the bike is not available or its battery is too low
   */
  ReservedVehicle reserve(String vehicleCode);

  /**
   * Checks that a held bike still has enough battery to be ridden (BR12, RIA-1155). The refusal
   * does not roll back the caller's transaction, so the caller can end the hold.
   *
   * @throws VehicleBatteryTooLowException when its latest battery reading is below the minimum
   */
  void requireBatteryToRide(UUID vehicleId);

  /**
   * Tells whether a held reservation's bike is still reserved (RIA-92).
   *
   * @return false for an unknown bike or one that left RESERVED, for example once a ticket took it
   *     out of service
   */
  boolean isReserved(UUID vehicleId);

  /**
   * Starts the ride once telemetry confirmed the unlock: the reserved bike is in use and leaves its
   * hub.
   *
   * @return false, changing nothing, when the bike is no longer reserved (for example, taken out of
   *     service)
   */
  boolean startRide(UUID vehicleId);

  /**
   * Releases a reservation that ended without a ride (BR11): a bike still reserved is available
   * again.
   */
  void release(UUID vehicleId);
}
