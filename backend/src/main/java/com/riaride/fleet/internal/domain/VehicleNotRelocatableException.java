package com.riaride.fleet.internal.domain;

/**
 * Thrown when a bike cannot be moved to another hub (RIA-133): only a bike that is docked and held
 * for nobody, available or in maintenance, can be.
 */
public class VehicleNotRelocatableException extends RuntimeException {

  /** Creates the exception with the message shown to the operator. */
  public VehicleNotRelocatableException() {
    super(
        "Only an available bike, or one in maintenance, can be moved to another hub."
            + " A reserved bike is held for a guest, a bike in use is not docked, and a retired"
            + " bike is out of the network.");
  }
}
