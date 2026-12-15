package com.riaride.accounts;

/**
 * Refuses to cancel a stay whose guest bought a pass: the platform cannot refund the price of a
 * pass (RIA-1147).
 */
public class StayHasPassException extends RuntimeException {

  /** Creates the exception with a fixed message. */
  public StayHasPassException() {
    super("The guest already bought a pass, which cannot be refunded, so the stay is kept");
  }
}
