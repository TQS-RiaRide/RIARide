package com.riaride.fleet;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

// Public API of the fleet module for the maintenance module (RIA-92). reportFault joins the
// caller's transaction, so the bike's new state is stored with the ticket or not at all. The
// vehicle row is locked, so a guest cannot book the bike between the check and the change.
public interface VehicleMaintenance {

  // A fault was reported on the bike: it leaves service, or, if it is in use, when its trip ends.
  // The code is compared regardless of case. Throws VehicleNotFoundException for an unknown code
  // and VehicleRetiredException for a retired bike; neither changes the bike.
  FaultyVehicle reportFault(String vehicleCode);

  // The current code and state of these bikes, for the tickets that name them (RIA-93). Reads
  // without locking; an id that names no bike is left out, and the order is not defined.
  List<VehicleCondition> conditions(Collection<UUID> vehicleIds);

  // The bike's last open ticket was closed after the repair (RIA-94): it returns to service. Joins
  // the caller's transaction and locks the vehicle row, as reportFault does, so the closed ticket
  // and the bike's new state are stored together. Throws VehicleNotFoundException for an unknown
  // id.
  ServiceReturn returnToService(UUID vehicleId);

  // Locks the bike's row until the caller's transaction ends (RIA-94), so the maintenance module
  // decides whether the bike returns to service while no other ticket of the bike is closed or
  // opened (reportFault locks the same row). Joins the caller's transaction. Throws
  // VehicleNotFoundException for an unknown id.
  void lock(UUID vehicleId);
}
