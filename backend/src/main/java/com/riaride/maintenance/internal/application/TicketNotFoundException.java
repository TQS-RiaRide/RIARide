package com.riaride.maintenance.internal.application;

// No ticket has this id (RIA-93).
public class TicketNotFoundException extends RuntimeException {

  public TicketNotFoundException() {
    super("No ticket has this id.");
  }
}
