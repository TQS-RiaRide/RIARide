package com.riaride.passes.internal.application;

/** Thrown when another request changed the rules of use at the same instant. */
public class UsageRuleChangedConcurrentlyException extends RuntimeException {

  /** Creates the exception with its message for the user. */
  public UsageRuleChangedConcurrentlyException() {
    super("The rules of use were changed at the same moment by another request. Try again.");
  }
}
