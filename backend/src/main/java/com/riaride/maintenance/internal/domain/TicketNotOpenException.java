package com.riaride.maintenance.internal.domain;

// The ticket is no longer open, so it cannot be assigned (RIA-93). The closed statuses arrive with
// RIA-94.
public class TicketNotOpenException extends RuntimeException {

  public TicketNotOpenException() {
    super("Only an open ticket can be assigned to a technician.");
  }
}
