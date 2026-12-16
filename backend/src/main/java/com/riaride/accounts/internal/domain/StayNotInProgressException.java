package com.riaride.accounts.internal.domain;

/** Signals a check-out of a stay that has not started, has ended or was cancelled. */
public class StayNotInProgressException extends RuntimeException {

  /** Creates the exception with a fixed message. */
  public StayNotInProgressException() {
    super("Only a stay in progress can be checked out");
  }
}
