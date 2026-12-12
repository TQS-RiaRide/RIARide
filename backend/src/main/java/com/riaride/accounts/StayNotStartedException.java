package com.riaride.accounts;

import java.time.LocalDate;

/**
 * Signals that the guest's stay is not active yet, because today in Vila Ria is before its check-in
 * day (BR1, RIA-1141). Until then the guest cannot sign up, buy a pass, book or ride.
 */
public class StayNotStartedException extends RuntimeException {

  private final LocalDate checkIn;

  /** Creates the exception for a stay that starts on this day, with its message for the guest. */
  public StayNotStartedException(LocalDate checkIn) {
    super("Your stay is not active yet. It starts on " + checkIn + ", the check-in date.");
    this.checkIn = checkIn;
  }

  /** The first day on which the stay is active. */
  public LocalDate checkIn() {
    return checkIn;
  }
}
