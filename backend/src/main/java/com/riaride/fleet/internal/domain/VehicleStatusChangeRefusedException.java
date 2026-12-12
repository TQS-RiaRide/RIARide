package com.riaride.fleet.internal.domain;

import java.util.Locale;

/**
 * Thrown when a bike cannot reach the asked status from its current one (RIA-91), for example when
 * an operator retires a bike in use.
 */
public class VehicleStatusChangeRefusedException extends RuntimeException {

  /**
   * Creates the exception, naming both statuses in the message.
   *
   * @param from the bike's current status
   * @param to the status that was asked for
   */
  public VehicleStatusChangeRefusedException(VehicleStatus from, VehicleStatus to) {
    super("A bike that is " + describe(from) + " cannot be changed to " + describe(to) + ".");
  }

  private static String describe(VehicleStatus status) {
    return status.name().toLowerCase(Locale.ROOT).replace('_', ' ');
  }
}
