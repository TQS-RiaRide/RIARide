package com.riaride.accounts.internal.application;

/**
 * Signals that every generated stay code was already taken.
 *
 * <p>With about 10^12 codes this signals a fault, such as a broken random generator, not a full
 * code space.
 */
public class StayCodeUnavailableException extends RuntimeException {

  /** Creates the exception; the message gives the number of attempts made. */
  public StayCodeUnavailableException(int attempts) {
    super("No free stay code after " + attempts + " attempts");
  }
}
