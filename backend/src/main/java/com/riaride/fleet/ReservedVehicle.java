package com.riaride.fleet;

import java.util.UUID;

/**
 * A vehicle reserved for a trip, with its type and the hub it was docked at when it was reserved.
 */
public record ReservedVehicle(UUID vehicleId, String code, VehicleType type, UUID hubId) {}
