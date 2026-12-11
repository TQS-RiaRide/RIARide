package com.riaride.accounts.internal.application;

/** Signals a user with the guest role who never signed up with a stay code. */
public class GuestAccountNotFoundException extends RuntimeException {

  /** Creates the exception with a fixed message. */
  public GuestAccountNotFoundException() {
    super("There is no guest account for this user.");
  }
}
