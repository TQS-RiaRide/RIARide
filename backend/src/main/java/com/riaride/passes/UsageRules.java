package com.riaride.passes;

import com.riaride.fleet.VehicleType;
import java.time.Duration;
import java.time.Instant;
import java.util.Set;
import java.util.UUID;

/**
 * Public API of the passes module for the trips module: the rules of use a hotel manager sets from
 * the backoffice (RIA-96, RIA-3823, architecture section 7).
 */
public interface UsageRules {

  /**
   * Returns how long a trip that started at the given time runs before overtime starts (BR7).
   *
   * <p>A change applies to trips that start after it, so a trip in progress keeps the rule it
   * started with, and a charge retried later works out the same amount.
   *
   * @throws IllegalStateException if no rule of use is in force at that time
   */
  Duration maxTripDurationAt(Instant tripStartedAt);

  /**
   * Tells whether the given hotel allows its guests to book and ride the given vehicle type
   * (RIA-3823, BR14).
   *
   * @param hotelId the guest's stay hotel id
   * @param vehicleType the vehicle type to check
   * @return true if allowed
   */
  boolean isVehicleTypeAllowed(UUID hotelId, VehicleType vehicleType);

  /**
   * Returns the set of vehicle types allowed by the given hotel (RIA-3823, BR14).
   *
   * @param hotelId the hotel id
   * @return unmodifiable set of allowed vehicle types
   */
  Set<VehicleType> allowedVehicleTypesFor(UUID hotelId);
}
