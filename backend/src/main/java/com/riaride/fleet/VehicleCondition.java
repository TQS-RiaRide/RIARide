package com.riaride.fleet;

import java.util.UUID;

/**
 * A bike's code and current lifecycle state, as other modules see it (RIA-93).
 *
 * @param vehicleId the bike's id
 * @param code the bike's code
 * @param status the name of the fleet's lifecycle state (AVAILABLE, RESERVED, IN_USE, MAINTENANCE
 *     or RETIRED)
 * @param maintenancePending whether a bike in use goes to maintenance when its trip ends (RIA-92)
 * @param hubName the name of the hub the bike is docked at, or null when it has none, as on a trip
 *     or once retired (RIA-1145)
 */
public record VehicleCondition(
    UUID vehicleId, String code, String status, boolean maintenancePending, String hubName) {}
