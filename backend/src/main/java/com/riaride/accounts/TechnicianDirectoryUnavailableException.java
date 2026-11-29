package com.riaride.accounts;

// The identity provider could not be reached or answered with an error, so whether a user is a
// technician is unknown (RIA-93). The message is for the logs only: it names the HTTP status or
// the class of the failure, never a response body or a request URI. The Keycloak adapter passes
// no cause, since the client's exception message can hold either.
public class TechnicianDirectoryUnavailableException extends RuntimeException {

  public TechnicianDirectoryUnavailableException(String message, Throwable cause) {
    super(message, cause);
  }
}
