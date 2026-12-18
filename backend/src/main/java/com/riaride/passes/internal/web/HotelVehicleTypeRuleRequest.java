package com.riaride.passes.internal.web;

import com.riaride.fleet.VehicleType;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import java.util.Set;

// Limits are also checked by the domain (HotelVehicleTypeRule) so API and domain share the message.
record HotelVehicleTypeRuleRequest(
    @NotNull(message = "The allowed vehicle types are required.")
        @NotEmpty(message = "At least one vehicle type must be allowed.")
        Set<VehicleType> allowedTypes) {}
