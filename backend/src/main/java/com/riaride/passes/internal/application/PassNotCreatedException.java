package com.riaride.passes.internal.application;

/**
 * Thrown when the card was charged but the pass could not be stored.
 *
 * <p>The charge is then refunded or, if the refund fails too, logged for a manual refund.
 */
public class PassNotCreatedException extends RuntimeException {

  /**
   * Creates the exception.
   *
   * @param cause the failure that kept the pass from being stored
   */
  public PassNotCreatedException(Throwable cause) {
    super("The pass could not be stored after the payment; the payment was refunded", cause);
  }
}
