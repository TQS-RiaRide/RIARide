package com.riaride.trips.internal.application;

/** Thrown when a user without an active stay tries to ride (BR1). */
public class NoActiveStayException extends RuntimeException {

  /** Creates the exception with the message shown to the guest. */
  public NoActiveStayException() {
    super("Only guests with an active stay can start a trip.");
  }
}
