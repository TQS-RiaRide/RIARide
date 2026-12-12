package com.riaride.passes.internal.application;

/**
 * Thrown when a guest who already holds an open pass tries to buy another (RIA-52).
 *
 * <p>A pending pass counts as open, so a concurrent purchase is refused too.
 */
public class PassAlreadyOpenException extends RuntimeException {

  /** Creates the exception with its message for the guest. */
  public PassAlreadyOpenException() {
    super("You already have a pass that is not used up. Use it before buying another.");
  }
}
