package com.riaride.passes.internal.application;

/** Thrown when a pass type has no base price yet. */
public class PassPriceNotSetException extends RuntimeException {

  /** Creates the exception with its message for the user. */
  public PassPriceNotSetException() {
    super("The price of this pass type is not set yet.");
  }
}
