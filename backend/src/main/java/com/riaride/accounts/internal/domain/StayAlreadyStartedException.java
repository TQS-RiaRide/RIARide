package com.riaride.accounts.internal.domain;

/** Signals a cancellation of a stay that has already started. */
public class StayAlreadyStartedException extends RuntimeException {

  /** Creates the exception with a fixed message. */
  public StayAlreadyStartedException() {
    super("The stay has already started, so it can no longer be cancelled");
  }
}
