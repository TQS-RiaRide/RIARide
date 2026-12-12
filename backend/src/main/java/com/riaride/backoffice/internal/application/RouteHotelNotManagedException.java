package com.riaride.backoffice.internal.application;

/** Thrown when a manager publishes a route that starts at a hotel they do not manage (RIA-115). */
public class RouteHotelNotManagedException extends RuntimeException {

  /** Creates the exception with a message naming the rule. */
  public RouteHotelNotManagedException() {
    super("You can only publish routes that start at the hotel you manage.");
  }
}
