package com.riaride.fleet.internal.application;

import com.riaride.fleet.internal.domain.LockState;
import com.riaride.fleet.internal.domain.Vehicle;
import com.riaride.fleet.internal.domain.VehicleStatus;
import com.riaride.fleet.internal.domain.VehicleType;
import java.time.Instant;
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
 * @param lockState the lock state of the latest reading, or null when unknown
 * @param reportedHubId the hub the latest reading named, or null when it named none (RIA-1135)
 * @param lastTelemetryAt when the latest reading was taken, or null before the first one
 */
public record HubVehicle(
    UUID id,
    String code,
    VehicleType type,
    VehicleStatus status,
    Integer batteryPct,
    boolean bookable,
    LockState lockState,
    UUID reportedHubId,
    Instant lastTelemetryAt) {

  /**
   * Returns the vehicle without its latest reading, which is operator data: a guest only needs to
   * know whether it can book the bike (#221 review).
   */
  public HubVehicle withoutReading() {
    return new HubVehicle(id, code, type, status, batteryPct, bookable, null, null, null);
  }

  static HubVehicle of(Vehicle vehicle, boolean bookable) {
    var battery = vehicle.battery();
    return new HubVehicle(
        vehicle.getId(),
        vehicle.getCode(),
        vehicle.getType(),
        vehicle.getStatus(),
        battery == null ? null : battery.percent(),
        bookable,
        vehicle.getLockState(),
        vehicle.getReportedHubId(),
        vehicle.getLastTelemetryAt());
  }
}
