package com.riaride.accounts.internal.application;

/** Signals that no stay has the given id. */
public class StayNotFoundException extends RuntimeException {

  /** Creates the exception with a fixed message. */
  public StayNotFoundException() {
    super("There is no stay with this id");
  }
}
