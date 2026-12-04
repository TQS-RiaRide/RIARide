package com.riaride.maintenance.internal.domain;

// A ticket is open until the technician it is assigned to closes it after the repair (RIA-94).
public enum TicketStatus {
  OPEN,
  CLOSED
}
