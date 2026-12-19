package com.riaride.telemetry;

/**
 * Commands the platform sends to a vehicle through the simulator's integration interface (ADR
 * 0006), with QoS 1.
 *
 * <p>Fire and forget: the vehicle answers with telemetry, which is how an unlock is confirmed. A
 * command that cannot be sent is logged and dropped, never thrown, so a trip whose unlock is lost
 * times out.
 */
public interface VehicleCommands {

  /** Asks the vehicle to unlock; telemetry reporting it UNLOCKED confirms it. */
  void unlock(String vehicleCode);

  /**
   * Asks the vehicle to lock.
   *
   * @param vehicleCode the vehicle's code
   * @param hubId the hub the vehicle locks at, or {@code null} to lock it where it is
   */
  void lock(String vehicleCode, String hubId);

  /**
   * Tells the vehicle that its battery was swapped to 100 % (RIA-3822).
   *
   * @param vehicleCode the vehicle's code
   */
  void swapBattery(String vehicleCode);
}
