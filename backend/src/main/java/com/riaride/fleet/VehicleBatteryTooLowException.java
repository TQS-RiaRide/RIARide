package com.riaride.fleet;

/**
 * Thrown when an available vehicle cannot be booked or ridden because its battery is below the
 * minimum (BR12). The guest is told the battery is the reason (RIA-1156).
 */
public class VehicleBatteryTooLowException extends VehicleNotBookableException {

  /**
   * Creates the exception naming the minimum battery.
   *
   * @param minimumPercent the battery a bike needs to be booked, in percent
   */
  public VehicleBatteryTooLowException(int minimumPercent) {
    super(
        "This bike's battery is too low to ride (below "
            + minimumPercent
            + " %). Choose another bike.");
  }
}
