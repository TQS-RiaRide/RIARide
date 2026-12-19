package com.riaride.fleet.internal.application;

import com.riaride.fleet.FaultyVehicle;
import com.riaride.fleet.ServiceReturn;
import com.riaride.fleet.VehicleCondition;
import com.riaride.fleet.VehicleMaintenance;
import com.riaride.fleet.VehicleNotFoundException;
import com.riaride.fleet.VehicleRetiredException;
import com.riaride.fleet.internal.domain.Hub;
import com.riaride.fleet.internal.domain.Vehicle;
import com.riaride.fleet.internal.domain.VehicleStatusChangeRefusedException;
import com.riaride.fleet.internal.persistence.HubRepository;
import com.riaride.fleet.internal.persistence.VehicleRepository;
import java.time.Clock;
import java.time.temporal.ChronoUnit;
import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.context.ApplicationEventPublisher;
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

  private final HubRepository hubs;

  private final ApplicationEventPublisher events;

  private final Clock clock;

  VehicleMaintenanceService(
      VehicleRepository vehicles,
      HubRepository hubs,
      ApplicationEventPublisher events,
      Clock clock) {
    this.vehicles = vehicles;
    this.hubs = hubs;
    this.events = events;
    this.clock = clock;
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
  @Transactional(propagation = Propagation.MANDATORY)
  public void swapBattery(UUID vehicleId) {
    var vehicle =
        vehicles.findByIdForUpdate(vehicleId).orElseThrow(VehicleNotFoundException::withId);
    try {
      vehicle.swapBattery(clock.instant().truncatedTo(ChronoUnit.MICROS));
    } catch (VehicleStatusChangeRefusedException refused) {
      throw new VehicleRetiredException();
    }
    events.publishEvent(new VehicleBatterySwapped(vehicle.getCode()));
  }

  @Override
  @Transactional(readOnly = true)
  public List<VehicleCondition> conditions(Collection<UUID> vehicleIds) {
    if (vehicleIds.isEmpty()) {
      return List.of();
    }
    var found = vehicles.findAllById(vehicleIds);
    // One query for the hubs, whatever the number of bikes (RIA-1145).
    var hubIds = found.stream().map(Vehicle::getHubId).filter(Objects::nonNull).distinct().toList();
    var hubNames =
        hubs.findAllById(hubIds).stream().collect(Collectors.toMap(Hub::getId, Hub::getName));
    return found.stream()
        .map(vehicle ->
            new VehicleCondition(
                vehicle.getId(),
                vehicle.getCode(),
                vehicle.getStatus().name(),
                vehicle.isMaintenancePending(),
                vehicle.getHubId() == null ? null : hubNames.get(vehicle.getHubId())))
        .toList();
  }
}
