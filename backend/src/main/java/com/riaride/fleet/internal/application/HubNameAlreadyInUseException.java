package com.riaride.fleet.internal.application;

/**
 * Thrown when another hub already has this name (exact match).
 *
 * <p>The message does not repeat the name.
 */
public class HubNameAlreadyInUseException extends RuntimeException {

  /** Creates the exception with a fixed message. */
  public HubNameAlreadyInUseException() {
    super("Another hub already has this name. Choose a different name.");
  }
}
