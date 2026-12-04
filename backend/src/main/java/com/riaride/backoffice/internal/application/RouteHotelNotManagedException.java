package com.riaride.backoffice.internal.application;

public class RouteHotelNotManagedException extends RuntimeException {

  public RouteHotelNotManagedException() {
    super("You can only publish routes that start at the hotel you manage.");
  }
}
