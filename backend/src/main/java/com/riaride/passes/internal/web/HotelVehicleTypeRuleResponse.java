package com.riaride.passes.internal.web;

import com.riaride.fleet.VehicleType;
import com.riaride.passes.internal.application.HotelVehicleTypeRuleService.HotelRuleView;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

// Response shape for per-hotel allowed vehicle types (RIA-3823, BR14).
record HotelVehicleTypeRuleResponse(
    UUID hotelId, String hotelName, List<VehicleType> allowedTypes, Instant updatedAt) {

  static HotelVehicleTypeRuleResponse from(HotelRuleView view) {
    var ordered =
        view.allowedTypes().stream().sorted(Comparator.comparingInt(Enum::ordinal)).toList();
    return new HotelVehicleTypeRuleResponse(
        view.hotelId(), view.hotelName(), ordered, view.updatedAt());
  }
}
