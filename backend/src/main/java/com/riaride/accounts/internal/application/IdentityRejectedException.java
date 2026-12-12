package com.riaride.accounts.internal.application;

/**
 * Signals that the identity provider refused the account's details, for example a password that
 * breaks a realm password policy.
 *
 * <p>Not an outage: retrying the same request will fail again.
 */
public class IdentityRejectedException extends RuntimeException {

  /**
   * Creates the exception.
   *
   * @param message why the details were refused
   * @param cause the underlying failure, or null
   */
  public IdentityRejectedException(String message, Throwable cause) {
    super(message, cause);
  }
}
