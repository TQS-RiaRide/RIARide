package com.riaride.fleet;

import java.util.UUID;

/**
 * A bike a fault was reported on, and what the fleet did with it (RIA-92).
 *
 * @param vehicleId the bike's id
 * @param code the bike's code, as stored
 * @param handling what the fleet did with the bike
 */
public record FaultyVehicle(UUID vehicleId, String code, FaultHandling handling) {}
