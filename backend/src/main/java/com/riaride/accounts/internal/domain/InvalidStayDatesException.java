package com.riaride.accounts.internal.domain;

/** Signals stay dates where check-out is not after check-in: a stay lasts at least one night. */
public class InvalidStayDatesException extends RuntimeException {

  /** Creates the exception with a fixed message. */
  public InvalidStayDatesException() {
    super("Check-out must be after check-in");
  }
}
