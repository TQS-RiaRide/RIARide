package com.riaride.backoffice.internal.application;

// The KPIs of a month are shown once it is over, so they no longer change (RIA-122).
public class MonthNotOverException extends RuntimeException {

  public MonthNotOverException() {
    super("The month is not over yet");
  }
}
