package com.riaride.trips.internal.domain;

import java.time.Duration;
import java.time.Instant;
import java.util.stream.Stream;

/**
 * The overtime rule (BR7, BR8, BR9).
 *
 * <p>Overtime is the time a trip runs beyond the earliest of three limits, the maximum trip
 * duration, the pass expiry and the end of the stay (architecture, section 7). The time beyond the
 * grace period is charged per started 15-minute block. The values are passed in, so the rule does
 * not depend on configuration; the Product Owner set 2.00 EUR per block and no grace period
 * (RIA-88).
 *
 * @param maxTripDuration the maximum trip duration, positive
 * @param grace how long after the earliest limit is not charged, never negative
 * @param pricePerBlockCents the price of each started 15-minute block, in euro cents, positive
 */
public record OvertimePolicy(Duration maxTripDuration, Duration grace, long pricePerBlockCents) {

  static final Duration BLOCK = Duration.ofMinutes(15);

  /**
   * Checks the rule's values.
   *
   * @throws IllegalArgumentException if the maximum trip duration is null or not positive, the
   *     grace period is null or negative, or the price per block is not positive
   */
  public OvertimePolicy {
    if (maxTripDuration == null || !maxTripDuration.isPositive()) {
      throw new IllegalArgumentException("The maximum trip duration must be positive");
    }
    if (grace == null || grace.isNegative()) {
      throw new IllegalArgumentException("The grace period cannot be negative");
    }
    if (pricePerBlockCents <= 0) {
      throw new IllegalArgumentException("The overtime price per block must be positive");
    }
  }

  /**
   * Returns the overtime of a trip that ran from {@code startedAt} to {@code endedAt}.
   *
   * <p>The time after {@link #overtimeStartsAt} is charged per started 15-minute block.
   *
   * @param startedAt when the trip started
   * @param endedAt when the trip ended
   * @param passExpiresAt when the pass expires
   * @param stayEndsAt when the guest's stay ends
   * @return the overtime, or {@link Overtime#NONE} when the trip ended before overtime started
   * @throws IllegalArgumentException if the trip ends before it starts
   * @throws ArithmeticException if the amount overflows a {@code long}
   */
  public Overtime overtimeOf(
      Instant startedAt, Instant endedAt, Instant passExpiresAt, Instant stayEndsAt) {
    if (endedAt.isBefore(startedAt)) {
      throw new IllegalArgumentException("A trip cannot end before it starts");
    }
    var charged = Duration.between(overtimeStartsAt(startedAt, passExpiresAt, stayEndsAt), endedAt);
    if (!charged.isPositive()) {
      return Overtime.NONE;
    }
    var blocks = charged.dividedBy(BLOCK);
    if (!charged.minus(BLOCK.multipliedBy(blocks)).isZero()) {
      blocks++;
    }
    return new Overtime(blocks, Math.multiplyExact(blocks, pricePerBlockCents));
  }

  /**
   * Returns when overtime starts: the earliest of the three limits, after the grace period.
   *
   * <p>A trip still in use is charged from this time (RIA-88).
   *
   * @param startedAt when the trip started
   * @param passExpiresAt when the pass expires
   * @param stayEndsAt when the guest's stay ends
   * @return when overtime starts
   */
  public Instant overtimeStartsAt(Instant startedAt, Instant passExpiresAt, Instant stayEndsAt) {
    return Stream.of(startedAt.plus(maxTripDuration), passExpiresAt, stayEndsAt)
        .min(Instant::compareTo)
        .orElseThrow()
        .plus(grace);
  }
}
