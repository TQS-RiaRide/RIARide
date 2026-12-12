package com.riaride.fleet;

/**
 * Thrown when no bike has the code or id given. The message says which of the two was looked up
 * (RIA-1127), so a log or an error response never blames a code for an unknown id.
 */
public class VehicleNotFoundException extends RuntimeException {

  private VehicleNotFoundException(String message) {
    super(message);
  }

  /**
   * Creates the exception for a bike looked up by its code.
   *
   * @return the exception, with the message "No bike has this code."
   */
  public static VehicleNotFoundException withCode() {
    return new VehicleNotFoundException("No bike has this code.");
  }

  /**
   * Creates the exception for a bike looked up by its id.
   *
   * @return the exception, with the message "No bike has this id."
   */
  public static VehicleNotFoundException withId() {
    return new VehicleNotFoundException("No bike has this id.");
  }
}
