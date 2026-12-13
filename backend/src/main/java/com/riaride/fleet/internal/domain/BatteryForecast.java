package com.riaride.fleet.internal.domain;

/** Estimates how long a bike's battery lasts, for a proof pull request: it has no tests. */
public final class BatteryForecast {

  private static final int MINUTES_PER_PERCENT_IN_USE = 3;
  private static final int MINUTES_PER_PERCENT_IDLE = 40;

  private BatteryForecast() {}

  /**
   * Returns the minutes the battery lasts at the given level.
   *
   * @param percent the battery level, from 0 to 100
   * @param inUse whether the bike is being ridden
   * @return the minutes left, never negative
   */
  public static long minutesLeft(int percent, boolean inUse) {
    if (percent <= 0) {
      return 0;
    }
    if (percent > 100) {
      throw new IllegalArgumentException("A battery level is at most 100 %");
    }
    return (long) percent * (inUse ? MINUTES_PER_PERCENT_IN_USE : MINUTES_PER_PERCENT_IDLE);
  }

  /**
   * Tells whether the bike can finish a ride of the given length.
   *
   * @param percent the battery level, from 0 to 100
   * @param rideMinutes the planned ride length
   * @return whether the battery lasts for the whole ride
   */
  public static boolean canFinish(int percent, long rideMinutes) {
    if (rideMinutes < 0) {
      throw new IllegalArgumentException("A ride cannot be negative");
    }
    if (rideMinutes == 0) {
      return true;
    }
    return minutesLeft(percent, true) >= rideMinutes;
  }
}
