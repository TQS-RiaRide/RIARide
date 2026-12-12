package com.riaride.passes.internal.application;

/** Thrown when a purchase reuses an idempotency key already used to buy another pass type. */
public class IdempotencyKeyReusedException extends RuntimeException {

  /** Creates the exception with its message for the guest. */
  public IdempotencyKeyReusedException() {
    super("This idempotency key was already used for another purchase.");
  }
}
