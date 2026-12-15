package com.riaride.accounts.internal.domain;

/**
 * The admin asked for a role that account administration does not give: guest and hotel manager are
 * not added to an existing account (RIA-113), and no account is created as guest or admin
 * (RIA-1148).
 */
public class RoleNotAssignableException extends RuntimeException {

  /** Creates the exception for the role that cannot be given. */
  public RoleNotAssignableException(Role role) {
    super("The role " + role + " cannot be given from account administration");
  }
}
