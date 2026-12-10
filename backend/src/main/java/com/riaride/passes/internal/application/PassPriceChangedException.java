package com.riaride.passes.internal.application;

/**
 * Thrown when the guest was shown a total that is no longer the price of the pass (review of #128).
 */
public class PassPriceChangedException extends RuntimeException {

  /** Creates the exception with its message for the guest. */
  public PassPriceChangedException() {
    super("The price of this pass has changed. Check the new price and try again.");
  }
}
