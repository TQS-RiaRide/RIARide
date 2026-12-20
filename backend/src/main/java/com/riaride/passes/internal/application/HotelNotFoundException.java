package com.riaride.passes.internal.application;

/** Thrown when no hotel of the group has the requested id (RIA-3823). */
public class HotelNotFoundException extends RuntimeException {

  /** Creates the exception with a safe message that does not repeat the id. */
  public HotelNotFoundException() {
    super("No hotel has that id.");
  }
}
