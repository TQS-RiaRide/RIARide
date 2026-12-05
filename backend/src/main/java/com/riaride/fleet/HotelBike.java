package com.riaride.fleet;

import java.util.UUID;

// A bike docked at a hotel's hub, which counts for that hotel's KPIs (RIA-122).
public record HotelBike(UUID vehicleId, UUID hotelId) {}
