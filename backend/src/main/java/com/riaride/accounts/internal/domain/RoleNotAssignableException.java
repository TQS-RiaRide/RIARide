package com.riaride.accounts.internal.domain;

/**
 * The admin asked for a role that is not given from account administration: guest comes with a stay
 * and hotel manager with a hotel (RIA-113).
 */
public class RoleNotAssignableException extends RuntimeException {

  /** Creates the exception for the role that cannot be given. */
  public RoleNotAssignableException(Role role) {
    super("The role " + role + " cannot be given from account administration");
  }
}
