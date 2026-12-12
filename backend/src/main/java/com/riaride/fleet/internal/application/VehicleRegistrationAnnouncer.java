package com.riaride.fleet.internal.application;

import com.riaride.fleet.internal.domain.Hub;
import com.riaride.fleet.internal.domain.Vehicle;
import com.riaride.fleet.internal.domain.VehicleStatus;
import com.riaride.fleet.internal.persistence.HubRepository;
import com.riaride.fleet.internal.persistence.VehicleRepository;
import com.riaride.telemetry.VehicleRegistrations;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

// Tells the simulator which vehicles exist (RIA-1143): each new one once its registration has
// committed, since the telemetry that answers must find it stored, and every stored one when the
// platform starts, for the vehicles registered before.
@Component
class VehicleRegistrationAnnouncer {

  private final VehicleRegistrations registrations;
  private final VehicleRepository vehicles;
  private final HubRepository hubs;

  VehicleRegistrationAnnouncer(
      VehicleRegistrations registrations, VehicleRepository vehicles, HubRepository hubs) {
    this.registrations = registrations;
    this.vehicles = vehicles;
    this.hubs = hubs;
  }

  @TransactionalEventListener
  void on(VehicleRegistered vehicle) {
    registrations.announce(
        vehicle.vehicleCode(), vehicle.hubId().toString(), vehicle.latitude(), vehicle.longitude());
  }

  // A retired vehicle has left the network, so it is not announced.
  @EventListener(ApplicationReadyEvent.class)
  void announceAll() {
    var hubsById =
        hubs.findAll().stream().collect(Collectors.toMap(Hub::getId, Function.identity()));
    vehicles.findAll().stream()
        .filter(vehicle -> vehicle.getStatus() != VehicleStatus.RETIRED)
        .forEach(vehicle -> announce(vehicle, hubsById));
  }

  // A docked vehicle starts at its hub. A ridden one has no hub, so it starts where it last
  // reported; with no reading there is nowhere to put it.
  private void announce(Vehicle vehicle, Map<UUID, Hub> hubsById) {
    var hub = vehicle.getHubId() == null ? null : hubsById.get(vehicle.getHubId());
    if (hub != null) {
      registrations.announce(
          vehicle.getCode(), hub.getId().toString(), hub.getLatitude(), hub.getLongitude());
    } else if (vehicle.getLatitude() != null && vehicle.getLongitude() != null) {
      registrations.announce(
          vehicle.getCode(), null, vehicle.getLatitude(), vehicle.getLongitude());
    }
  }
}
