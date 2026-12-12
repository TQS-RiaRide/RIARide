package com.riaride.trips.internal.application;

/**
 * Thrown when ending a trip that is not in use (RIA-55).
 *
 * <p>Only a trip in use can end: one still starting, failed or already ended cannot.
 */
public class TripNotInProgressException extends RuntimeException {

  /** Creates the exception with the message shown to the guest. */
  public TripNotInProgressException() {
    super("This trip is not in progress, so it cannot be ended.");
  }
}
