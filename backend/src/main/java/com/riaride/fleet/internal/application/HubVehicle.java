package com.riaride.fleet.internal.application;

import com.riaride.fleet.internal.domain.Vehicle;
import com.riaride.fleet.internal.domain.VehicleStatus;
import com.riaride.fleet.internal.domain.VehicleType;
import java.util.UUID;

/**
 * A vehicle at a hub as the guest and the operator see it.
 *
 * @param id the vehicle's id, which lets the operator change the vehicle's state (RIA-91)
 * @param code the vehicle's code
 * @param type the vehicle's type
 * @param status the vehicle's lifecycle status
 * @param batteryPct the latest battery reading in percent, or null before the first telemetry
 *     reading
 * @param bookable whether a guest can book the vehicle now (BR12)
 */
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
