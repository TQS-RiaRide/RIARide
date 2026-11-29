package com.riaride.accounts;

// The identity provider could not be reached or answered with an error, so whether a user is a
// technician is unknown (RIA-93). The message is for the logs only: it may name an HTTP status,
// and it never holds a response body.
public class TechnicianDirectoryUnavailableException extends RuntimeException {

  public TechnicianDirectoryUnavailableException(String message, Throwable cause) {
    super(message, cause);
  }
}
