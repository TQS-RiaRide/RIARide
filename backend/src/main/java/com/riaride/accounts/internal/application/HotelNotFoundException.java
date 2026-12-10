package com.riaride.accounts.internal.application;

import java.util.UUID;

/** Signals that no hotel of the group has the id given for a stay. */
public class HotelNotFoundException extends RuntimeException {

  /** Creates the exception; the message names the hotel id that was not found. */
  public HotelNotFoundException(UUID hotelId) {
    super("Hotel " + hotelId + " does not exist");
  }
}
