package com.riaride.accounts.internal.domain;

/** A staff role was requested for a guest account, which is never staff (RIA-4183). */
public class GuestCannotBeStaffException extends RuntimeException {

  /** Creates the exception for the role that was refused. */
  public GuestCannotBeStaffException(Role role) {
    super("A guest account cannot be given the role " + role);
  }
}
