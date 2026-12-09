package com.riaride.trips.internal.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import net.jqwik.api.Arbitraries;
import net.jqwik.api.Arbitrary;
import net.jqwik.api.Combinators;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.Provide;
import net.jqwik.api.constraints.LongRange;

// Property-based test (jqwik, Surefire): the overtime rule (BR7, BR8, BR9) over the whole input
// space, not only the boundaries OvertimePolicyTest picks (RIA-1114). Each property runs on 1,000
// generated cases: any policy the constructor accepts, and a trip, a pass expiry and an end of stay
// anywhere from two days before the trip starts to three days after. jqwik shrinks a failing case
// to the smallest one before reporting it.
class OvertimePolicyPropertiesTest {

  private static final Instant STARTED = Instant.parse("2026-12-01T10:00:00Z");
  private static final long MINUTES_IN_THREE_DAYS = 3 * 24 * 60;
  private static final long MINUTES_IN_TWO_DAYS = 2 * 24 * 60;

  // Any policy: maximum trip of 1 minute to 10 hours, grace of 0 to 1 hour, 1 to 1,000 cents.
  @Provide
  Arbitrary<OvertimePolicy> policies() {
    return Combinators.combine(
            Arbitraries.longs().between(1, 600),
            Arbitraries.longs().between(0, 60),
            Arbitraries.longs().between(1, 1000))
        .as((maxMinutes, graceMinutes, price) ->
            new OvertimePolicy(
                Duration.ofMinutes(maxMinutes), Duration.ofMinutes(graceMinutes), price));
  }

  private static Instant minutesAfterStart(long minutes) {
    return STARTED.plus(Duration.ofMinutes(minutes));
  }

  @Property
  void shouldNeverChargeANegativeNumberOfBlocks(
      @ForAll("policies") OvertimePolicy policy,
      @ForAll @LongRange(min = 0, max = MINUTES_IN_THREE_DAYS) long tripMinutes,
      @ForAll @LongRange(min = -MINUTES_IN_TWO_DAYS, max = MINUTES_IN_THREE_DAYS) long passExpiry,
      @ForAll @LongRange(min = -MINUTES_IN_TWO_DAYS, max = MINUTES_IN_THREE_DAYS) long stayEnd) {
    var overtime =
        policy.overtimeOf(
            STARTED,
            minutesAfterStart(tripMinutes),
            minutesAfterStart(passExpiry),
            minutesAfterStart(stayEnd));

    assertThat(overtime.blocks()).isNotNegative();
    assertThat(overtime.amountCents()).isNotNegative();
  }

  @Property
  void shouldChargeTheBlocksTimesThePricePerBlock(
      @ForAll("policies") OvertimePolicy policy,
      @ForAll @LongRange(min = 0, max = MINUTES_IN_THREE_DAYS) long tripMinutes,
      @ForAll @LongRange(min = -MINUTES_IN_TWO_DAYS, max = MINUTES_IN_THREE_DAYS) long passExpiry,
      @ForAll @LongRange(min = -MINUTES_IN_TWO_DAYS, max = MINUTES_IN_THREE_DAYS) long stayEnd) {
    var overtime =
        policy.overtimeOf(
            STARTED,
            minutesAfterStart(tripMinutes),
            minutesAfterStart(passExpiry),
            minutesAfterStart(stayEnd));

    assertThat(overtime.amountCents()).isEqualTo(overtime.blocks() * policy.pricePerBlockCents());
  }

  // A longer trip never costs less: the same trip, ended later, has at least as many blocks.
  @Property
  void shouldNeverChargeFewerBlocksWhenTheTripGetsLonger(
      @ForAll("policies") OvertimePolicy policy,
      @ForAll @LongRange(min = 0, max = MINUTES_IN_THREE_DAYS) long tripMinutes,
      @ForAll @LongRange(min = 0, max = 24 * 60) long extraMinutes,
      @ForAll @LongRange(min = -MINUTES_IN_TWO_DAYS, max = MINUTES_IN_THREE_DAYS) long passExpiry,
      @ForAll @LongRange(min = -MINUTES_IN_TWO_DAYS, max = MINUTES_IN_THREE_DAYS) long stayEnd) {
    var shorter =
        policy.overtimeOf(
            STARTED,
            minutesAfterStart(tripMinutes),
            minutesAfterStart(passExpiry),
            minutesAfterStart(stayEnd));
    var longer =
        policy.overtimeOf(
            STARTED,
            minutesAfterStart(tripMinutes + extraMinutes),
            minutesAfterStart(passExpiry),
            minutesAfterStart(stayEnd));

    assertThat(longer.blocks()).isGreaterThanOrEqualTo(shorter.blocks());
  }

  // Overtime is charged exactly when the trip ends after overtime starts: the earliest of the
  // three limits plus the grace period.
  @Property
  void shouldChargeOvertimeOnlyForATripThatEndsAfterOvertimeStarts(
      @ForAll("policies") OvertimePolicy policy,
      @ForAll @LongRange(min = 0, max = MINUTES_IN_THREE_DAYS) long tripMinutes,
      @ForAll @LongRange(min = -MINUTES_IN_TWO_DAYS, max = MINUTES_IN_THREE_DAYS) long passExpiry,
      @ForAll @LongRange(min = -MINUTES_IN_TWO_DAYS, max = MINUTES_IN_THREE_DAYS) long stayEnd) {
    var endedAt = minutesAfterStart(tripMinutes);
    var passExpiresAt = minutesAfterStart(passExpiry);
    var stayEndsAt = minutesAfterStart(stayEnd);

    var overtime = policy.overtimeOf(STARTED, endedAt, passExpiresAt, stayEndsAt);

    var overtimeStartsAt = policy.overtimeStartsAt(STARTED, passExpiresAt, stayEndsAt);
    assertThat(overtime.blocks() > 0).isEqualTo(endedAt.isAfter(overtimeStartsAt));
  }

  // A block is 15 minutes, started or not: the blocks cover the time charged, with less than one
  // block to spare.
  @Property
  void shouldChargeTheFewestBlocksThatCoverTheOvertime(
      @ForAll("policies") OvertimePolicy policy,
      @ForAll @LongRange(min = 0, max = MINUTES_IN_THREE_DAYS) long tripMinutes,
      @ForAll @LongRange(min = -MINUTES_IN_TWO_DAYS, max = MINUTES_IN_THREE_DAYS) long passExpiry,
      @ForAll @LongRange(min = -MINUTES_IN_TWO_DAYS, max = MINUTES_IN_THREE_DAYS) long stayEnd) {
    var endedAt = minutesAfterStart(tripMinutes);
    var passExpiresAt = minutesAfterStart(passExpiry);
    var stayEndsAt = minutesAfterStart(stayEnd);

    var overtime = policy.overtimeOf(STARTED, endedAt, passExpiresAt, stayEndsAt);

    var charged =
        Duration.between(policy.overtimeStartsAt(STARTED, passExpiresAt, stayEndsAt), endedAt);
    if (overtime.blocks() > 0) {
      var covered = OvertimePolicy.BLOCK.multipliedBy(overtime.blocks());
      assertThat(covered).isGreaterThanOrEqualTo(charged);
      assertThat(covered.minus(OvertimePolicy.BLOCK)).isLessThan(charged);
    }
  }
}
