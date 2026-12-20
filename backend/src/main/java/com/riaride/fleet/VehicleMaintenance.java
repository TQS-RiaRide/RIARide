package com.riaride.fleet;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

/**
 * Public API of the fleet module for the maintenance module (RIA-92).
 *
 * <p>{@link #reportFault} joins the caller's transaction, so the bike's new state is stored with
 * the ticket or not at all. The vehicle row is locked, so a guest cannot book the bike between the
 * check and the change.
 */
public interface VehicleMaintenance {

  /**
   * Records a fault on the bike: it leaves service now, or, if it is in use, when its trip ends.
   *
   * <p>The code is compared regardless of case. Neither exception changes the bike.
   *
   * @return the bike and what the fleet did with it
   * @throws VehicleNotFoundException when no bike has this code
   * @throws VehicleRetiredException when the bike is retired
   */
  FaultyVehicle reportFault(String vehicleCode);

  /**
   * Returns the current code and state of these bikes, for the tickets that name them (RIA-93).
   *
   * <p>Reads without locking; an id that names no bike is left out, and the order is not defined.
   */
  List<VehicleCondition> conditions(Collection<UUID> vehicleIds);

  /**
   * Returns the bike to service after its last open ticket was closed after the repair (RIA-94).
   *
   * <p>Joins the caller's transaction and locks the vehicle row, as {@link #reportFault} does, so
   * the closed ticket and the bike's new state are stored together.
   *
   * @return what the fleet did with the bike
   * @throws VehicleNotFoundException when no bike has this id
   */
  ServiceReturn returnToService(UUID vehicleId);

  /**
   * Locks the bike's row until the caller's transaction ends (RIA-94).
   *
   * <p>The maintenance module then decides whether the bike returns to service while no other
   * ticket of the bike is closed or opened ({@link #reportFault} locks the same row). Joins the
   * caller's transaction.
   *
   * @throws VehicleNotFoundException when no bike has this id
   */
  void lock(UUID vehicleId);

  /**
   * Records a battery swap on the bike, setting its battery to 100 % and notifying the simulator
   * after the transaction commits (RIA-3822).
   *
   * <p>Joins the caller's transaction and locks the vehicle row.
   *
   * @throws VehicleNotFoundException when no bike has this id
   * @throws VehicleRetiredException when the bike is retired
   */
  void swapBattery(UUID vehicleId);
}
