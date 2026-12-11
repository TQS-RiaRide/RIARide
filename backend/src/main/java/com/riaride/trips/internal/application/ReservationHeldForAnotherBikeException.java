package com.riaride.trips.internal.application;

/**
 * Thrown when a trip is started on another bike than the one the pass still holds.
 *
 * <p>After a failed start the pass still holds its bike until the reservation expires (BR11, BR13).
 */
public class ReservationHeldForAnotherBikeException extends RuntimeException {

  /** Creates the exception with the message shown to the guest. */
  public ReservationHeldForAnotherBikeException() {
    super("Your pass holds another bike until its reservation expires.");
  }
}
