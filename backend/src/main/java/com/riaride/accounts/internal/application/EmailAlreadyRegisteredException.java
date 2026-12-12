package com.riaride.accounts.internal.application;

/**
 * Signals that the email of a sign-up already belongs to an account: a stored guest or another user
 * of the identity provider.
 */
public class EmailAlreadyRegisteredException extends RuntimeException {

  /** Creates the exception with a fixed message that does not repeat the email. */
  public EmailAlreadyRegisteredException() {
    super("An account with this email already exists.");
  }
}
