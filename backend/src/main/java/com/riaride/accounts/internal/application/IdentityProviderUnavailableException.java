package com.riaride.accounts.internal.application;

/** Signals that the identity provider could not be reached or answered with an error. */
public class IdentityProviderUnavailableException extends RuntimeException {

  /**
   * Creates the exception.
   *
   * @param message what failed, for the logs
   * @param cause the underlying failure, or null; the Keycloak adapter passes none, since the
   *     client's exception message can hold the response body or the request URI
   */
  public IdentityProviderUnavailableException(String message, Throwable cause) {
    super(message, cause);
  }
}
