package com.riaride.trips.internal.application;

/**
 * Thrown when booking a bike for a pass that still holds one (RIA-90).
 *
 * <p>A pass holds one bike at a time, so it cannot book another while a booking is still held (BR6,
 * BR11).
 */
public class ReservationAlreadyHeldException extends RuntimeException {

  /** Creates the exception with the message shown to the guest. */
  public ReservationAlreadyHeldException() {
    super("This pass already holds a booked bike. Start a trip on it or wait until it expires.");
  }
}
