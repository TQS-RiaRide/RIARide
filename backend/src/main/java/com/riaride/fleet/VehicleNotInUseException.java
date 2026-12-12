package com.riaride.fleet;

/**
 * Thrown when the bike is not in use, so it has no ride to end (RIA-55): for example, a concurrent
 * end of the same trip docked it first.
 */
public class VehicleNotInUseException extends RuntimeException {

  /** Creates the exception with a fixed message. */
  public VehicleNotInUseException() {
    super("This bike is not in use.");
  }
}
