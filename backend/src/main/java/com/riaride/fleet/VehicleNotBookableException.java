package com.riaride.fleet;

/**
 * Thrown when the vehicle cannot be booked now: it is not available, or its battery is below the
 * minimum (BR12), which {@link VehicleBatteryTooLowException} names.
 */
public class VehicleNotBookableException extends RuntimeException {

  /** Creates the exception with a fixed message. */
  public VehicleNotBookableException() {
    this("This bike is not available now. Choose another bike.");
  }

  /**
   * Creates the exception with a message for the guest.
   *
   * @param message why the bike cannot be booked
   */
  protected VehicleNotBookableException(String message) {
    super(message);
  }
}
