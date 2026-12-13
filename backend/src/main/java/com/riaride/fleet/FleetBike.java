package com.riaride.fleet;

import java.time.Instant;
import java.util.UUID;

/**
 * A bike of the fleet, neither retired nor deactivated, for the service KPIs (RIA-122, RIA-1130).
 *
 * @param vehicleId the bike
 * @param hubId the hub it is docked at now, or null while it is ridden
 * @param registeredAt when it was registered
 */
public record FleetBike(UUID vehicleId, UUID hubId, Instant registeredAt) {}
