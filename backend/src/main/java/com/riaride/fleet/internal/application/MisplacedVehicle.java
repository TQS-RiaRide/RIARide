package com.riaride.fleet.internal.application;

import java.util.UUID;

// A docked bike reported itself locked at another hub (RIA-1135): once the reading commits, it is
// sent LOCK at the hub the platform has it at.
record MisplacedVehicle(String vehicleCode, UUID hubId) {}
