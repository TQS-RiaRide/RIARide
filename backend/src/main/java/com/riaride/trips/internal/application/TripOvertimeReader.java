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

// Reads a trip's overtime for the guest (RIA-88, RIA-89), with the same rule the charge uses
// (OvertimeChargeListener): the maximum duration in force when the trip started, the pass expiry
// and the end of the stay. Nothing for a trip that never started. An ended trip's charge status
// comes from the payments ledger, under the key the charge uses.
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

  // The overtime due on an ended trip: the amount it recorded when it ended (RIA-114), or, for a
  // trip that ended before that, the amount computed as above.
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
    var status =
        charged.blocks() == 0
            ? OvertimeStatus.NONE
            : statusOf("trip-" + trip.getId() + ":overtime");
    return Optional.of(
        new TripOvertime(
            startsAt, new OvertimeOutcome(charged.blocks(), charged.amountCents(), status)));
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
