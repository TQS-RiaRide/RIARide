package com.riaride.maintenance.internal.domain;

// Only the technician the ticket is assigned to can close it (RIA-94); a ticket assigned to nobody
// cannot be closed. The message never names a technician.
public class NotAssignedTechnicianException extends RuntimeException {

  public NotAssignedTechnicianException() {
    super("Only the technician assigned to the ticket can close it.");
  }
}
