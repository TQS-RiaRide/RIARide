package com.riaride.fleet;

import java.time.Instant;
import java.util.UUID;

/** A bike of a hotel's fleet, docked at one of its hubs, and when it was registered (RIA-122). */
public record HotelBike(UUID vehicleId, UUID hotelId, Instant registeredAt) {}
