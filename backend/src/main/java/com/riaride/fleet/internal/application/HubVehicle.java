package com.riaride.fleet.internal.application;

import com.riaride.fleet.internal.domain.Vehicle;
import com.riaride.fleet.internal.domain.VehicleStatus;
import com.riaride.fleet.internal.domain.VehicleType;
import java.util.UUID;

// A vehicle at a hub as the guest and the operator see it. batteryPct is null before the first
// telemetry reading; the id lets the operator change the vehicle's state (RIA-91).
public record HubVehicle(
    UUID id,
    String code,
    VehicleType type,
    VehicleStatus status,
    Integer batteryPct,
    boolean bookable) {

  static HubVehicle of(Vehicle vehicle, boolean bookable) {
    var battery = vehicle.battery();
    return new HubVehicle(
        vehicle.getId(),
        vehicle.getCode(),
        vehicle.getType(),
        vehicle.getStatus(),
        battery == null ? null : battery.percent(),
        bookable);
  }
}
