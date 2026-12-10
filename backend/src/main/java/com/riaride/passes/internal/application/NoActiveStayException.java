package com.riaride.passes.internal.application;

/** Thrown when a user who is not a guest with an active stay tries to buy a pass (BR1). */
public class NoActiveStayException extends RuntimeException {

  /** Creates the exception with its message for the guest. */
  public NoActiveStayException() {
    super("Only guests with an active stay can buy a pass.");
  }
}
