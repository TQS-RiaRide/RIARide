package com.riaride.fleet.internal.application;

import com.riaride.fleet.FaultyVehicle;
import com.riaride.fleet.ServiceReturn;
import com.riaride.fleet.VehicleCondition;
import com.riaride.fleet.VehicleMaintenance;
import com.riaride.fleet.VehicleNotFoundException;
import com.riaride.fleet.VehicleRetiredException;
import com.riaride.fleet.internal.domain.VehicleStatusChangeRefusedException;
import com.riaride.fleet.internal.persistence.VehicleRepository;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

// Takes a faulty bike out of service for the maintenance module (RIA-92). MANDATORY: the change to
// the bike is stored with the ticket, in the maintenance module's transaction, or not at all. The
// rules per lifecycle state are in Vehicle.reportFault. A closed ticket returns the bike to
// service the same way (RIA-94, Vehicle.returnToService).
@Service
class VehicleMaintenanceService implements VehicleMaintenance {

  private final VehicleRepository vehicles;

  VehicleMaintenanceService(VehicleRepository vehicles) {
    this.vehicles = vehicles;
  }

  // noRollbackFor: nothing is written before these exceptions, and the telemetry path (RIA-97)
  // catches them inside the port's shared transaction. Without it that transaction would become
  // rollback-only and every fault for an unregistered bike would end in an
  // UnexpectedRollbackException.
  @Override
  @Transactional(
      propagation = Propagation.MANDATORY,
      noRollbackFor = {VehicleNotFoundException.class, VehicleRetiredException.class})
  public FaultyVehicle reportFault(String vehicleCode) {
    var vehicle =
        vehicles.findByCodeForUpdate(vehicleCode).orElseThrow(VehicleNotFoundException::withCode);
    try {
      return new FaultyVehicle(vehicle.getId(), vehicle.getCode(), vehicle.reportFault());
    } catch (VehicleStatusChangeRefusedException refused) {
      // Only a retired bike refuses a fault; the maintenance module sees public types only.
      throw new VehicleRetiredException();
    }
  }

  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public ServiceReturn returnToService(UUID vehicleId) {
    return vehicles
        .findByIdForUpdate(vehicleId)
        .orElseThrow(VehicleNotFoundException::withId)
        .returnToService();
  }

  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public void lock(UUID vehicleId) {
    vehicles.findByIdForUpdate(vehicleId).orElseThrow(VehicleNotFoundException::withId);
  }

  @Override
  @Transactional(readOnly = true)
  public List<VehicleCondition> conditions(Collection<UUID> vehicleIds) {
    if (vehicleIds.isEmpty()) {
      return List.of();
    }
    return vehicles.findAllById(vehicleIds).stream()
        .map(vehicle ->
            new VehicleCondition(
                vehicle.getId(),
                vehicle.getCode(),
                vehicle.getStatus().name(),
                vehicle.isMaintenancePending()))
        .toList();
  }
}
