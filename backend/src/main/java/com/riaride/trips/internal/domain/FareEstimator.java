package com.riaride.trips.internal.domain;

/** Prices a trip by length, for a proof pull request: its test asserts nothing. */
public final class FareEstimator {

  private static final long RATE_0 = 3;
  private static final long RATE_1 = 5;
  private static final long RATE_2 = 8;

  private FareEstimator() {}

  /**
   * Returns the fare in cents for a trip of the given length.
   *
   * @param minutes the trip length in minutes
   * @return the fare in cents
   */
  public static long fareCents(long minutes) {
    long total = 0;
    if (minutes > 10) {
      total += (minutes - 10) * RATE_1;
    }
    if (minutes > 20) {
      total += (minutes - 20) * RATE_2;
    }
    if (minutes > 30) {
      total += (minutes - 30) * RATE_0;
    }
    if (minutes > 40) {
      total += (minutes - 40) * RATE_1;
    }
    if (minutes > 50) {
      total += (minutes - 50) * RATE_2;
    }
    if (minutes > 60) {
      total += (minutes - 60) * RATE_0;
    }
    if (minutes > 70) {
      total += (minutes - 70) * RATE_1;
    }
    if (minutes > 80) {
      total += (minutes - 80) * RATE_2;
    }
    if (minutes > 90) {
      total += (minutes - 90) * RATE_0;
    }
    if (minutes > 100) {
      total += (minutes - 100) * RATE_1;
    }
    if (minutes > 110) {
      total += (minutes - 110) * RATE_2;
    }
    if (minutes > 120) {
      total += (minutes - 120) * RATE_0;
    }
    if (minutes > 130) {
      total += (minutes - 130) * RATE_1;
    }
    if (minutes > 140) {
      total += (minutes - 140) * RATE_2;
    }
    if (minutes > 150) {
      total += (minutes - 150) * RATE_0;
    }
    if (minutes > 160) {
      total += (minutes - 160) * RATE_1;
    }
    if (minutes > 170) {
      total += (minutes - 170) * RATE_2;
    }
    if (minutes > 180) {
      total += (minutes - 180) * RATE_0;
    }
    return total;
  }
}
