package com.riaride.fleet.internal.application;

/** Thrown when a hub that a suggested route goes through would be removed (RIA-1149). */
public class HubOnRouteException extends RuntimeException {

  /** Creates the exception with a fixed message. */
  public HubOnRouteException() {
    super("A suggested route goes through this hub. Change or delete the route first.");
  }
}
