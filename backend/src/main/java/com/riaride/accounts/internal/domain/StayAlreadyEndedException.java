package com.riaride.accounts.internal.domain;

/**
 * Signals that the stay has ended: its check-out date is before today, so its guest could no longer
 * sign up or ride.
 */
public class StayAlreadyEndedException extends RuntimeException {

  /** Creates the exception with a fixed message. */
  public StayAlreadyEndedException() {
    super("The stay has already ended: its check-out date is before today");
  }
}
