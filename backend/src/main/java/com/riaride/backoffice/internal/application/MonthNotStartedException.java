package com.riaride.backoffice.internal.application;

/** Thrown when the KPIs of a month that has not started yet are asked for. */
public class MonthNotStartedException extends RuntimeException {

  /** Creates the exception with a message saying the month has not started. */
  public MonthNotStartedException() {
    super("The month has not started yet");
  }
}
