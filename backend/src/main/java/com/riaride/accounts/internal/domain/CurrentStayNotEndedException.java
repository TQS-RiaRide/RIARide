package com.riaride.accounts.internal.domain;

/** Signals an attempt to replace a stay that has not ended: an account has one stay at a time. */
public class CurrentStayNotEndedException extends RuntimeException {

  /** Creates the exception with a message that says when a new stay can be added. */
  public CurrentStayNotEndedException() {
    super("A new stay can be added only after your current stay has ended.");
  }
}
