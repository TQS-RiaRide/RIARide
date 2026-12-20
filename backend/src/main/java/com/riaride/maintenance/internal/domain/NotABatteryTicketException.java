package com.riaride.maintenance.internal.domain;

/**
 * Thrown when a technician tries to record a battery swap on a ticket that is not a battery ticket
 * (RIA-3822).
 */
public class NotABatteryTicketException extends RuntimeException {

  /** Creates the exception with a fixed message. */
  public NotABatteryTicketException() {
    super("Only a battery ticket can record a battery swap.");
  }
}
