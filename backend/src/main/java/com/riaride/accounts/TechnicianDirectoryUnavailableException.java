package com.riaride.accounts;

/**
 * Signals that the identity provider could not be reached or answered with an error, so whether a
 * user is a technician is unknown (RIA-93).
 *
 * <p>The message is for the logs only: it names the HTTP status or the class of the failure, never
 * a response body or a request URI. The Keycloak adapter passes no cause, since the client's
 * exception message can hold either.
 */
public class TechnicianDirectoryUnavailableException extends RuntimeException {

  /**
   * Creates the exception with a message for the logs.
   *
   * @param message the HTTP status or the class of the failure
   * @param cause the underlying failure, or null
   */
  public TechnicianDirectoryUnavailableException(String message, Throwable cause) {
    super(message, cause);
  }
}
