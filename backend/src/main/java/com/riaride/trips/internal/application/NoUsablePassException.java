package com.riaride.trips.internal.application;

/** Thrown when the guest has no paid pass that has not ended (BR2, BR4). */
public class NoUsablePassException extends RuntimeException {

  /** Creates the exception with the message shown to the guest. */
  public NoUsablePassException() {
    super("You need a valid pass to start a trip.");
  }
}
