package com.riaride.fleet.internal.web;

import jakarta.validation.constraints.NotNull;
import java.util.UUID;

// The hub to move the bike to (RIA-133).
record RelocateVehicleRequest(@NotNull UUID hubId) {}
