package com.riaride.passes.internal.domain;

/**
 * Raised when damage is attributed to a guest whose pass deposit is no longer {@code HELD}
 * (RIA-114).
 */
public class DepositAlreadySettledException extends RuntimeException {

  /**
   * Creates the exception with a safe problem-detail message.
   *
   * @param message explanation suitable for an RFC 9457 problem detail
   */
  public DepositAlreadySettledException(String message) {
    super(message);
  }
}
