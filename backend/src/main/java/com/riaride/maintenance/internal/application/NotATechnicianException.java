package com.riaride.maintenance.internal.application;

/**
 * Signals that the user named as the ticket's technician is not one: no such user, a disabled user,
 * or a user without the technician role (RIA-93).
 *
 * <p>The message never repeats the user id.
 */
public class NotATechnicianException extends RuntimeException {

  /** Creates the exception with a fixed message. */
  public NotATechnicianException() {
    super("The user is not an enabled technician of the platform.");
  }
}
