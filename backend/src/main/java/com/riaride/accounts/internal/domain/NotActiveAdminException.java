package com.riaride.accounts.internal.domain;

/**
 * The caller of an account administration endpoint is no longer an active admin: their token still
 * says so, but the identity provider's current state does not (RIA-4181).
 */
public class NotActiveAdminException extends RuntimeException {

  /** Creates the exception for a caller who lost the admin role or was deactivated. */
  public NotActiveAdminException() {
    super("Only an active admin can administer accounts");
  }
}
