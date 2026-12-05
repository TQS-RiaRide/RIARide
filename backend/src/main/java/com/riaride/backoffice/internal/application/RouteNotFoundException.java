package com.riaride.backoffice.internal.application;

public class RouteNotFoundException extends RuntimeException {

  public RouteNotFoundException() {
    super("No route has this id.");
  }
}
