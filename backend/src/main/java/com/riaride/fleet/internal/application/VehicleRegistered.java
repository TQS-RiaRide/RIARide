package com.riaride.fleet.internal.application;

import java.util.UUID;

// A vehicle was registered at a hub (RIA-57), with that hub's position.
record VehicleRegistered(String vehicleCode, UUID hubId, double latitude, double longitude) {}
