package com.riaride.fleet.internal.application;

/**
 * Thrown when a hotel manager tries to change a hub of another hotel; they may change only the hubs
 * of their hotel and the tourist spots.
 */
public class HubAccessDeniedException extends RuntimeException {

  /** Creates the exception with a fixed message. */
  public HubAccessDeniedException() {
    super("A hotel manager can change only the hubs of their hotel and the tourist spots.");
  }
}
