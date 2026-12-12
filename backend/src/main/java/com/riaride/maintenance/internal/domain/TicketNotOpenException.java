package com.riaride.maintenance.internal.domain;

/**
 * Signals that the ticket is no longer open, so it can neither be assigned (RIA-93) nor closed
 * again (RIA-94).
 */
public class TicketNotOpenException extends RuntimeException {

  /** Creates the exception with the message for an assignment of a closed ticket. */
  public TicketNotOpenException() {
    this("Only an open ticket can be assigned to a technician.");
  }

  /** Creates the exception with this message, such as the one for a second close. */
  public TicketNotOpenException(String message) {
    super(message);
  }
}
