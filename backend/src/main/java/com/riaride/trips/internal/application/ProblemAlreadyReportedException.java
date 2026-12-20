package com.riaride.trips.internal.application;

/** Thrown when a guest reports a second problem with the same trip (RIA-133). */
public class ProblemAlreadyReportedException extends RuntimeException {

  /** Creates the exception with the message shown to the guest. */
  public ProblemAlreadyReportedException() {
    super("You already reported a problem with this trip. The operator has it.");
  }
}
