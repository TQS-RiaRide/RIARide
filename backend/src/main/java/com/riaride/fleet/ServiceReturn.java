package com.riaride.fleet;

/**
 * What the fleet did with a bike whose last open ticket was closed (RIA-94).
 *
 * <p>{@code BACK_IN_SERVICE}: it became available again. {@code PENDING_CLEARED}: it is in use and
 * is no longer flagged to go to maintenance when its trip ends. {@code UNCHANGED}: nothing changed
 * (it was already in service, or it is retired and never returns).
 */
public enum ServiceReturn {
  BACK_IN_SERVICE,
  PENDING_CLEARED,
  UNCHANGED
}
