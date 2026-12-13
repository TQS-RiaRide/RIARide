package com.riaride.telemetry;

/**
 * Tells the simulator which vehicles exist, through the same integration interface as the commands
 * (ADR 0006), so a vehicle the operator registers starts reporting telemetry (RIA-1143).
 *
 * <p>Fire and forget: a vehicle announced while the broker is unreachable is sent once it is back,
 * and announcing a vehicle again is harmless. Never throws.
 */
public interface VehicleRegistrations {

  /**
   * Announces a vehicle.
   *
   * @param vehicleCode the vehicle's code
   * @param hubId the hub the vehicle is docked at, or {@code null} while it is ridden
   * @param latitude the hub's latitude, or the vehicle's last known one, in decimal degrees
   * @param longitude the matching longitude in decimal degrees
   */
  void announce(String vehicleCode, String hubId, double latitude, double longitude);
}
