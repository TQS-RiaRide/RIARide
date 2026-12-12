package com.riaride.trips.internal.application;

/** Thrown when the pass already has a trip starting or in use (BR6). */
public class TripAlreadyInProgressException extends RuntimeException {

  /** Creates the exception with the message shown to the guest. */
  public TripAlreadyInProgressException() {
    super("This pass already has a trip in progress.");
  }
}
