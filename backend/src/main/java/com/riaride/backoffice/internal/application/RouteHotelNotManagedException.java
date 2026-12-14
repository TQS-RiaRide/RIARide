package com.riaride.backoffice.internal.application;

/** Thrown when a manager publishes, edits or deletes a route of a hotel they do not manage. */
public class RouteHotelNotManagedException extends RuntimeException {

  /** Creates the exception with a message naming the rule. */
  public RouteHotelNotManagedException() {
    super("You can only publish or change routes that start at the hotel you manage.");
  }
}
