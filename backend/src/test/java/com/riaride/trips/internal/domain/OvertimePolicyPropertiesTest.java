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
// anywhere from two days before the trip starts to three days after, to the second, so a limit
// passed by one second is generated too. jqwik shrinks a failing case to the smallest one before
// reporting it. The expected start of overtime is worked out here, from BR7 to BR9, never by the
// code under test.
class OvertimePolicyPropertiesTest {

  private static final Instant STARTED = Instant.parse("2026-12-01T10:00:00Z");
  private static final long THREE_DAYS = 3 * 24 * 60 * 60;
  private static final long TWO_DAYS = 2 * 24 * 60 * 60;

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

  private static Instant secondsAfterStart(long seconds) {
    return STARTED.plusSeconds(seconds);
  }

  // BR7 to BR9: overtime starts at the earliest of the maximum trip duration after the start, the
  // pass expiry and the end of the stay, plus the grace period.
  private static Instant expectedOvertimeStart(
      OvertimePolicy policy, Instant passExpiresAt, Instant stayEndsAt) {
    var earliest = STARTED.plus(policy.maxTripDuration());
    if (passExpiresAt.isBefore(earliest)) {
      earliest = passExpiresAt;
    }
    if (stayEndsAt.isBefore(earliest)) {
      earliest = stayEndsAt;
    }
    return earliest.plus(policy.grace());
  }

  @Property
  void shouldNeverChargeANegativeNumberOfBlocks(
      @ForAll("policies") OvertimePolicy policy,
      @ForAll @LongRange(min = 0, max = THREE_DAYS) long tripSeconds,
      @ForAll @LongRange(min = -TWO_DAYS, max = THREE_DAYS) long passExpiry,
      @ForAll @LongRange(min = -TWO_DAYS, max = THREE_DAYS) long stayEnd) {
    var overtime =
        policy.overtimeOf(
            STARTED,
            secondsAfterStart(tripSeconds),
            secondsAfterStart(passExpiry),
            secondsAfterStart(stayEnd));

    assertThat(overtime.blocks()).isNotNegative();
    assertThat(overtime.amountCents()).isNotNegative();
  }

  @Property
  void shouldChargeTheBlocksTimesThePricePerBlock(
      @ForAll("policies") OvertimePolicy policy,
      @ForAll @LongRange(min = 0, max = THREE_DAYS) long tripSeconds,
      @ForAll @LongRange(min = -TWO_DAYS, max = THREE_DAYS) long passExpiry,
      @ForAll @LongRange(min = -TWO_DAYS, max = THREE_DAYS) long stayEnd) {
    var overtime =
        policy.overtimeOf(
            STARTED,
            secondsAfterStart(tripSeconds),
            secondsAfterStart(passExpiry),
            secondsAfterStart(stayEnd));

    assertThat(overtime.amountCents()).isEqualTo(overtime.blocks() * policy.pricePerBlockCents());
  }

  // A longer trip never costs less: the same trip, ended later, has at least as many blocks.
  @Property
  void shouldNeverChargeFewerBlocksWhenTheTripGetsLonger(
      @ForAll("policies") OvertimePolicy policy,
      @ForAll @LongRange(min = 0, max = THREE_DAYS) long tripSeconds,
      @ForAll @LongRange(min = 0, max = 24 * 60 * 60) long extraSeconds,
      @ForAll @LongRange(min = -TWO_DAYS, max = THREE_DAYS) long passExpiry,
      @ForAll @LongRange(min = -TWO_DAYS, max = THREE_DAYS) long stayEnd) {
    var shorter =
        policy.overtimeOf(
            STARTED,
            secondsAfterStart(tripSeconds),
            secondsAfterStart(passExpiry),
            secondsAfterStart(stayEnd));
    var longer =
        policy.overtimeOf(
            STARTED,
            secondsAfterStart(tripSeconds + extraSeconds),
            secondsAfterStart(passExpiry),
            secondsAfterStart(stayEnd));

    assertThat(longer.blocks()).isGreaterThanOrEqualTo(shorter.blocks());
  }

  // Overtime is charged exactly when the trip ends after overtime starts: the earliest of the
  // three limits plus the grace period.
  @Property
  void shouldChargeOvertimeOnlyForATripThatEndsAfterOvertimeStarts(
      @ForAll("policies") OvertimePolicy policy,
      @ForAll @LongRange(min = 0, max = THREE_DAYS) long tripSeconds,
      @ForAll @LongRange(min = -TWO_DAYS, max = THREE_DAYS) long passExpiry,
      @ForAll @LongRange(min = -TWO_DAYS, max = THREE_DAYS) long stayEnd) {
    var endedAt = secondsAfterStart(tripSeconds);
    var passExpiresAt = secondsAfterStart(passExpiry);
    var stayEndsAt = secondsAfterStart(stayEnd);

    var overtime = policy.overtimeOf(STARTED, endedAt, passExpiresAt, stayEndsAt);

    var overtimeStartsAt = expectedOvertimeStart(policy, passExpiresAt, stayEndsAt);
    assertThat(overtime.blocks() > 0).isEqualTo(endedAt.isAfter(overtimeStartsAt));
  }

  // A block is 15 minutes, started or not: the blocks cover the time charged, with less than one
  // block to spare.
  @Property
  void shouldChargeTheFewestBlocksThatCoverTheOvertime(
      @ForAll("policies") OvertimePolicy policy,
      @ForAll @LongRange(min = 0, max = THREE_DAYS) long tripSeconds,
      @ForAll @LongRange(min = -TWO_DAYS, max = THREE_DAYS) long passExpiry,
      @ForAll @LongRange(min = -TWO_DAYS, max = THREE_DAYS) long stayEnd) {
    var endedAt = secondsAfterStart(tripSeconds);
    var passExpiresAt = secondsAfterStart(passExpiry);
    var stayEndsAt = secondsAfterStart(stayEnd);

    var overtime = policy.overtimeOf(STARTED, endedAt, passExpiresAt, stayEndsAt);

    var charged =
        Duration.between(expectedOvertimeStart(policy, passExpiresAt, stayEndsAt), endedAt);
    if (overtime.blocks() > 0) {
      var covered = OvertimePolicy.BLOCK.multipliedBy(overtime.blocks());
      assertThat(covered).isGreaterThanOrEqualTo(charged);
      assertThat(covered.minus(OvertimePolicy.BLOCK)).isLessThan(charged);
    }
  }
}
