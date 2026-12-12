package com.riaride.accounts.internal.application;

/** Signals that a hotel manager tried to register a stay at a hotel they do not manage. */
public class HotelAccessDeniedException extends RuntimeException {

  /** Creates the exception with a fixed message. */
  public HotelAccessDeniedException() {
    super("You can only register stays at the hotel you manage");
  }
}
