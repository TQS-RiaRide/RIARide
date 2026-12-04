package com.riaride.maintenance.internal.domain;

// The ticket is no longer open, so it can neither be assigned (RIA-93) nor closed again (RIA-94).
public class TicketNotOpenException extends RuntimeException {

  public TicketNotOpenException() {
    this("Only an open ticket can be assigned to a technician.");
  }

  public TicketNotOpenException(String message) {
    super(message);
  }
}
