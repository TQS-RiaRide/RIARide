package com.riaride.maintenance.internal.application;

/** Signals that no ticket has the given id (RIA-93). */
public class TicketNotFoundException extends RuntimeException {

  /** Creates the exception with a fixed message. */
  public TicketNotFoundException() {
    super("No ticket has this id.");
  }
}
