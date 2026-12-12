package com.riaride.maintenance.internal.domain;

/**
 * Signals that only the technician the ticket is assigned to can close it (RIA-94).
 *
 * <p>A ticket assigned to nobody cannot be closed. The message never names a technician.
 */
public class NotAssignedTechnicianException extends RuntimeException {

  /** Creates the exception with a fixed message. */
  public NotAssignedTechnicianException() {
    super("Only the technician assigned to the ticket can close it.");
  }
}
