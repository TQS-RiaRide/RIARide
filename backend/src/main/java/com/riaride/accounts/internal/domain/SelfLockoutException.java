package com.riaride.accounts.internal.domain;

/**
 * An admin tried to remove their own admin role or deactivate their own account, which would lock
 * them out of account administration (RIA-113).
 */
public class SelfLockoutException extends RuntimeException {

  /** Creates the exception with the reason the change is refused. */
  public SelfLockoutException(String message) {
    super(message);
  }
}
