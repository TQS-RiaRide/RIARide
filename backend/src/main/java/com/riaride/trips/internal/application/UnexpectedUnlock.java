package com.riaride.trips.internal.application;

import java.util.UUID;

// A docked bike reported itself unlocked well after its latest trip ended (RIA-1134): once the
// transaction commits, the bike is sent LOCK at the hub that trip ended at.
record UnexpectedUnlock(String vehicleCode, UUID hubId) {}
