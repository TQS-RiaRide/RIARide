package com.riaride.fleet;

/** Thrown when no bike has the code or id given. */
public class VehicleNotFoundException extends RuntimeException {

  /** Creates the exception with a fixed message. */
  public VehicleNotFoundException() {
    super("No bike has this code.");
  }
}
