package com.riaride.fleet;

/** Thrown when no hub has the id another module gave (RIA-55). */
public class UnknownHubException extends RuntimeException {

  /** Creates the exception with a fixed message. */
  public UnknownHubException() {
    super("No hub has this id.");
  }
}
