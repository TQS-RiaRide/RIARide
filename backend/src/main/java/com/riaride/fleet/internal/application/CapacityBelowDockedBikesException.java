package com.riaride.fleet.internal.application;

/**
 * Thrown when a new hub capacity is below the bikes already docked there, so they would not fit.
 *
 * <p>The count is given, since it is the hub's own state, not a value the client sent.
 */
public class CapacityBelowDockedBikesException extends RuntimeException {

  private final long dockedBikes;

  /**
   * Creates the exception, naming the docked bikes in the message.
   *
   * @param dockedBikes how many bikes are docked at the hub now
   */
  public CapacityBelowDockedBikesException(long dockedBikes) {
    super(
        "The hub has "
            + dockedBikes
            + " bikes docked, so its capacity cannot be lower. Move bikes elsewhere first.");
    this.dockedBikes = dockedBikes;
  }

  public long getDockedBikes() {
    return dockedBikes;
  }
}
