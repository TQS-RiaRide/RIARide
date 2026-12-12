package com.riaride.fleet.internal.application;

/**
 * Thrown when another vehicle already has this code.
 *
 * <p>The message does not repeat the code.
 */
public class VehicleCodeAlreadyInUseException extends RuntimeException {

  /** Creates the exception with a fixed message. */
  public VehicleCodeAlreadyInUseException() {
    super("Another vehicle already has this code. Choose a different code.");
  }
}
