package com.riaride.passes.internal.application;

/** Thrown when a hotel manager tries to change another hotel's vehicle type rules (RIA-3823). */
public class HotelRuleAccessDeniedException extends RuntimeException {

  /** Creates the exception with a safe message. */
  public HotelRuleAccessDeniedException() {
    super("You can only change the rules for your own hotel.");
  }
}
