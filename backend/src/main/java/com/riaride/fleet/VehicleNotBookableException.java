package com.riaride.fleet;

/**
 * Thrown when the vehicle cannot be booked now: it is not available, or its battery is below the
 * minimum (BR12).
 */
public class VehicleNotBookableException extends RuntimeException {

  /** Creates the exception with a fixed message. */
  public VehicleNotBookableException() {
    super("This bike cannot be booked now.");
  }
}
