package com.riaride.fleet.internal.application;

import java.util.UUID;

// An operator moved a docked bike to another hub (RIA-133): once the move commits, the bike is sent
// LOCK at that hub, so its next reading names it.
record VehicleRelocated(String vehicleCode, UUID hubId) {}
