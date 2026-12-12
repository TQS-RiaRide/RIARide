package com.riaride.accounts.internal.application;

/** The admin named an account the identity provider does not have. */
public class AccountNotFoundException extends RuntimeException {

  /** Creates the exception. */
  public AccountNotFoundException() {
    super("No account has this id");
  }
}
