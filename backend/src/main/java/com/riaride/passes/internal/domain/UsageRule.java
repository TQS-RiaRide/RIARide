package com.riaride.passes.internal.domain;

import com.riaride.UuidEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

/**
 * The rules of use in force from a moment on (RIA-96).
 *
 * <p>A change never edits a rule: it adds one from the moment it is made, so the rule a trip
 * started under can still be read when its overtime is charged, or charged again after a failure
 * (RIA-88). For now the rule holds the maximum trip duration (BR7); the other thresholds stay in
 * configuration (architecture, section 7).
 */
@Entity
@Table(name = "usage_rule")
public class UsageRule extends UuidEntity {

  // A quarter of an hour, the overtime block, up to a whole day.
  public static final int MIN_MAX_TRIP_DURATION_MINUTES = 15;
  public static final int MAX_MAX_TRIP_DURATION_MINUTES = 24 * 60;

  @Column(name = "max_trip_duration_minutes", nullable = false, updatable = false)
  private int maxTripDurationMinutes;

  @Column(name = "effective_from", nullable = false, updatable = false)
  private Instant effectiveFrom;

  /** Creates an empty rule for JPA. */
  protected UsageRule() {
    // for JPA
  }

  private UsageRule(int maxTripDurationMinutes, Instant effectiveFrom) {
    super(UUID.randomUUID());
    this.maxTripDurationMinutes = maxTripDurationMinutes;
    this.effectiveFrom = effectiveFrom;
  }

  /**
   * Creates a rule of use that applies from the given moment.
   *
   * @param effectiveFrom when the rule starts to apply
   * @param maxTripDurationMinutes the maximum trip duration (BR7), from {@link
   *     #MIN_MAX_TRIP_DURATION_MINUTES} to {@link #MAX_MAX_TRIP_DURATION_MINUTES} minutes
   * @throws IllegalArgumentException if {@code effectiveFrom} is {@code null}
   * @throws InvalidUsageRuleException if the duration is out of that range
   */
  public static UsageRule from(Instant effectiveFrom, int maxTripDurationMinutes) {
    if (effectiveFrom == null) {
      throw new IllegalArgumentException("A rule of use applies from a moment");
    }
    if (maxTripDurationMinutes < MIN_MAX_TRIP_DURATION_MINUTES
        || maxTripDurationMinutes > MAX_MAX_TRIP_DURATION_MINUTES) {
      throw new InvalidUsageRuleException(
          "maxTripDurationMinutes",
          "The maximum trip duration must be from "
              + MIN_MAX_TRIP_DURATION_MINUTES
              + " minutes to "
              + MAX_MAX_TRIP_DURATION_MINUTES / 60
              + " hours.");
    }
    return new UsageRule(maxTripDurationMinutes, effectiveFrom);
  }

  public int getMaxTripDurationMinutes() {
    return maxTripDurationMinutes;
  }

  /** Returns the maximum trip duration (BR7). */
  public Duration maxTripDuration() {
    return Duration.ofMinutes(maxTripDurationMinutes);
  }

  public Instant getEffectiveFrom() {
    return effectiveFrom;
  }
}
