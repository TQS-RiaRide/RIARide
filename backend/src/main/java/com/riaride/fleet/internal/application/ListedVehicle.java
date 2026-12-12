package com.riaride.fleet.internal.application;

import com.riaride.fleet.internal.domain.Vehicle;
import com.riaride.fleet.internal.domain.VehicleStatus;
import com.riaride.fleet.internal.domain.VehicleType;
import java.util.UUID;

/**
 * A registered vehicle as the fleet list shows it.
 *
 * @param id the vehicle's id
 * @param code the vehicle's code
 * @param type the vehicle's type
 * @param status the vehicle's lifecycle status
 * @param batteryPct the latest battery reading in percent, or null before the first telemetry
 *     reading
 * @param bookable whether a guest can book the vehicle now (BR12)
 * @param hubId the hub the vehicle is docked at, or null for a vehicle in use or retired
 */
public record ListedVehicle(
    UUID id,
    String code,
    VehicleType type,
    VehicleStatus status,
    Integer batteryPct,
    boolean bookable,
    UUID hubId) {

  static ListedVehicle of(Vehicle vehicle, boolean bookable) {
    var battery = vehicle.battery();
    return new ListedVehicle(
        vehicle.getId(),
        vehicle.getCode(),
        vehicle.getType(),
        vehicle.getStatus(),
        battery == null ? null : battery.percent(),
        bookable,
        vehicle.getHubId());
  }
}
