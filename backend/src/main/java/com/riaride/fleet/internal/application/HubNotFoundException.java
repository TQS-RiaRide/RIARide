package com.riaride.fleet.internal.application;

/** Thrown when no hub has the id given. */
public class HubNotFoundException extends RuntimeException {

  /** Creates the exception with a fixed message. */
  public HubNotFoundException() {
    super("No hub has this id.");
  }
}
