package com.riaride.trips.internal.application;

import com.riaride.passes.PassUsage;
import com.riaride.passes.UsageRules;
import com.riaride.payments.OvertimeChargeResult;
import com.riaride.payments.OvertimeCharges;
import com.riaride.trips.internal.domain.OvertimePolicy;
import com.riaride.trips.internal.domain.Trip;
import com.riaride.trips.internal.domain.TripStatus;
import java.util.Optional;
import org.springframework.stereotype.Component;

/**
 * Reads a trip's overtime for the guest (RIA-88, RIA-89).
 *
 * <p>It uses the same rule the charge uses (OvertimeChargeListener): the maximum duration in force
 * when the trip started, the pass expiry and the end of the stay. Nothing for a trip that never
 * started. An ended trip's amount is the one it recorded when it ended (RIA-114), so a later change
 * to the overtime settings does not change what the guest sees. Its charge status comes from the
 * payments ledger, under the key the charge uses.
 */
@Component
public class TripOvertimeReader {

  private final PassUsage passes;
  private final OvertimeCharges charges;
  private final UsageRules rules;
  private final OvertimeProperties overtime;

  TripOvertimeReader(
      PassUsage passes, OvertimeCharges charges, UsageRules rules, OvertimeProperties overtime) {
    this.passes = passes;
    this.charges = charges;
    this.rules = rules;
    this.overtime = overtime;
  }

  /**
   * Returns the overtime due on an ended trip, in euro cents.
   *
   * @param trip an ended trip
   * @return the amount the trip recorded when it ended (RIA-114), or, for a trip that ended before
   *     that, the amount computed with the rule above
   */
  public long overtimeCentsOf(Trip trip) {
    var recorded = trip.recordedOvertimeCents();
    if (recorded.isPresent()) {
      return recorded.getAsLong();
    }
    var limits = passes.limitsOf(trip.getPassId());
    return policyFor(trip)
        .overtimeOf(trip.getStartedAt(), trip.getEndedAt(), limits.expiresAt(), limits.stayEndsAt())
        .amountCents();
  }

  /**
   * Returns what the guest is told about the trip's overtime.
   *
   * <p>For a trip not ended yet only the time overtime starts is given. For an ended trip the
   * amount is the one the trip recorded when it ended (RIA-114), computed with the rule above only
   * for a trip that ended before that. The blocks are not recorded, so they are always computed.
   * The status is NONE when the amount is zero, otherwise read from the payments ledger (PENDING
   * while nothing is recorded there).
   *
   * @param trip the trip to read
   * @return the trip's overtime, or empty for a trip that never started
   */
  public Optional<TripOvertime> of(Trip trip) {
    if (trip.getStartedAt() == null) {
      return Optional.empty();
    }
    var limits = passes.limitsOf(trip.getPassId());
    var policy = policyFor(trip);
    var startsAt =
        policy.overtimeStartsAt(trip.getStartedAt(), limits.expiresAt(), limits.stayEndsAt());
    if (trip.getStatus() != TripStatus.ENDED) {
      return Optional.of(new TripOvertime(startsAt, null));
    }
    var charged =
        policy.overtimeOf(
            trip.getStartedAt(), trip.getEndedAt(), limits.expiresAt(), limits.stayEndsAt());
    var amountCents = trip.recordedOvertimeCents().orElse(charged.amountCents());
    var status =
        amountCents == 0 ? OvertimeStatus.NONE : statusOf("trip-" + trip.getId() + ":overtime");
    return Optional.of(
        new TripOvertime(startsAt, new OvertimeOutcome(charged.blocks(), amountCents, status)));
  }

  private OvertimePolicy policyFor(Trip trip) {
    return new OvertimePolicy(
        rules.maxTripDurationAt(trip.getStartedAt()),
        overtime.grace(),
        overtime.pricePerBlockCents());
  }

  private OvertimeStatus statusOf(String key) {
    return charges
        .resultOf(key)
        .map(result ->
            result == OvertimeChargeResult.CHARGED ? OvertimeStatus.CHARGED : OvertimeStatus.UNPAID)
        .orElse(OvertimeStatus.PENDING);
  }
}
