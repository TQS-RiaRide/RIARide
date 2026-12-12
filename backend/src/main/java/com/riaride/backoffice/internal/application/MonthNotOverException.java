package com.riaride.backoffice.internal.application;

/**
 * Thrown when the KPIs of a month that is not over are asked for; they are shown only once the
 * month ends, so they no longer change (RIA-122).
 */
public class MonthNotOverException extends RuntimeException {

  /** Creates the exception with a message saying the month is not over. */
  public MonthNotOverException() {
    super("The month is not over yet");
  }
}
