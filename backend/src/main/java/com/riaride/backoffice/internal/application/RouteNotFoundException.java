package com.riaride.backoffice.internal.application;

/** Thrown when no suggested route has the requested id. */
public class RouteNotFoundException extends RuntimeException {

  /** Creates the exception with a message saying no route has the id. */
  public RouteNotFoundException() {
    super("No route has this id.");
  }
}
