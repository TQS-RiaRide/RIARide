package com.riaride.trips.internal.application;

import com.riaride.fleet.VehicleType;

/**
 * Thrown when a guest tries to book or start a vehicle whose type is not allowed by their hotel
 * (RIA-3823, BR14).
 */
public class VehicleTypeNotAllowedException extends RuntimeException {

  private final VehicleType vehicleType;

  /** Creates the exception for the disallowed vehicle type. */
  public VehicleTypeNotAllowedException(VehicleType vehicleType) {
    super("Your hotel does not allow this vehicle type (" + vehicleType + ").");
    this.vehicleType = vehicleType;
  }

  /** Returns the vehicle type that was refused. */
  public VehicleType vehicleType() {
    return vehicleType;
  }
}
