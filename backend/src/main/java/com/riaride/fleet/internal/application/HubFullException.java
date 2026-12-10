package com.riaride.fleet.internal.application;

/** Thrown when every slot of the hub is taken by a docked vehicle (BR10). */
public class HubFullException extends RuntimeException {

  /** Creates the exception with a fixed message. */
  public HubFullException() {
    super("The hub has no free slot. Choose another hub or free a slot first.");
  }
}
