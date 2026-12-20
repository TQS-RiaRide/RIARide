package com.riaride.passes.internal.application;

import com.riaride.fleet.VehicleType;
import com.riaride.passes.UsageRules;
import com.riaride.passes.internal.domain.UsageRule;
import com.riaride.passes.internal.persistence.UsageRuleRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Set;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Reads and changes the rules of use (RIA-96, RIA-3823).
 *
 * <p>A change applies from the moment it is made; the unique effective_from lets only one of two
 * changes made at the same instant through.
 */
@Service
public class UsageRuleService implements UsageRules {

  private final UsageRuleRepository rules;
  private final HotelVehicleTypeRuleService hotelVehicleTypeRules;
  private final Clock clock;

  /** Creates the service with the rule repository, per-hotel vehicle type rules, and clock. */
  public UsageRuleService(
      UsageRuleRepository rules, HotelVehicleTypeRuleService hotelVehicleTypeRules, Clock clock) {
    this.rules = rules;
    this.hotelVehicleTypeRules = hotelVehicleTypeRules;
    this.clock = clock;
  }

  /**
   * Returns the rule of use in force now.
   *
   * @throws IllegalStateException if no rule of use is in force
   */
  @Transactional(readOnly = true)
  public UsageRule current() {
    return inForceAt(clock.instant());
  }

  /**
   * Adds a rule of use that applies from now.
   *
   * @param maxTripDurationMinutes the maximum trip duration (BR7), in minutes
   * @return the stored rule
   * @throws com.riaride.passes.internal.domain.InvalidUsageRuleException if the duration is not
   *     from 15 minutes to 24 hours
   * @throws UsageRuleChangedConcurrentlyException if another change was made at the same instant
   */
  @Transactional
  public UsageRule change(int maxTripDurationMinutes) {
    var rule = UsageRule.from(clock.instant(), maxTripDurationMinutes);
    try {
      return rules.saveAndFlush(rule);
    } catch (DataIntegrityViolationException sameInstant) {
      throw new UsageRuleChangedConcurrentlyException();
    }
  }

  @Override
  @Transactional(readOnly = true)
  public Duration maxTripDurationAt(Instant tripStartedAt) {
    return inForceAt(tripStartedAt).maxTripDuration();
  }

  @Override
  @Transactional(readOnly = true)
  public boolean isVehicleTypeAllowed(UUID hotelId, VehicleType vehicleType) {
    return hotelVehicleTypeRules.isAllowed(hotelId, vehicleType);
  }

  @Override
  @Transactional(readOnly = true)
  public Set<VehicleType> allowedVehicleTypesFor(UUID hotelId) {
    return hotelVehicleTypeRules.allowedTypesFor(hotelId);
  }

  private UsageRule inForceAt(Instant at) {
    return rules
        .findFirstByEffectiveFromLessThanEqualOrderByEffectiveFromDesc(at)
        .orElseThrow(() -> new IllegalStateException("No rule of use is in force"));
  }
}
