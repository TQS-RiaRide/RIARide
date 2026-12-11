package com.riaride.fleet;

/**
 * Thrown when the bike was retired: it never returns to service, so no fault can be reported on it
 * (RIA-92).
 */
public class VehicleRetiredException extends RuntimeException {

  /** Creates the exception with a fixed message. */
  public VehicleRetiredException() {
    super("The bike is retired and never returns to service.");
  }
}
