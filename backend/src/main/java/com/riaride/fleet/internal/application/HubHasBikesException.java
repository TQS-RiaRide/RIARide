package com.riaride.fleet.internal.application;

/** Thrown when a hub with bikes docked would be removed (RIA-1149). */
public class HubHasBikesException extends RuntimeException {

  /** Creates the exception with a fixed message. */
  public HubHasBikesException() {
    super("Move the bikes docked at this hub before removing it.");
  }
}
