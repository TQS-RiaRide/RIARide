package com.riaride.trips.internal.application;

/**
 * Thrown when a guest reports a problem with a trip that never gave them the bike (RIA-133).
 *
 * <p>Only a trip in use or just ended can have one: one still starting, or failed, cannot.
 */
public class ProblemNotReportableException extends RuntimeException {

  /** Creates the exception with the message shown to the guest. */
  public ProblemNotReportableException() {
    super("You can report a problem only with a bike you are riding or have just returned.");
  }
}
