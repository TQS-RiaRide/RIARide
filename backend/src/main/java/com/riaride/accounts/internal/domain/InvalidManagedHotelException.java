package com.riaride.accounts.internal.domain;

/**
 * A new account's hotel does not fit its role (RIA-1148): a hotel manager needs a hotel of the
 * group, and no other role takes one.
 */
public class InvalidManagedHotelException extends RuntimeException {

  /** Creates the exception with the reason. */
  public InvalidManagedHotelException(String reason) {
    super(reason);
  }
}
