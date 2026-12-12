package com.riaride.maintenance.internal.domain;

/**
 * The state of a ticket: open until the technician it is assigned to closes it after the repair
 * (RIA-94).
 */
public enum TicketStatus {
  OPEN,
  CLOSED
}
