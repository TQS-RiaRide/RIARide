package com.riaride.fleet.internal.web;

import com.riaride.fleet.internal.application.HubVehicle;
import com.riaride.fleet.internal.application.ListHubVehiclesService;
import com.riaride.fleet.internal.domain.VehicleType;
import java.util.List;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

// The vehicles at a hub, each marked bookable by BR12 (RIA-59), optionally of one type
// (?type=E_BIKE, RIA-53). Guests see it to choose a bike; operators and admins to follow the
// fleet, so only they also get each bike's latest reading (RIA-1135).
@RestController
@RequestMapping("/api/v1/hubs/{hubId}/vehicles")
class HubVehiclesController {

  private final ListHubVehiclesService listHubVehicles;

  HubVehiclesController(ListHubVehiclesService listHubVehicles) {
    this.listHubVehicles = listHubVehicles;
  }

  @GetMapping
  @PreAuthorize("hasAnyRole('GUEST', 'OPERATOR', 'ADMIN')")
  List<HubVehicle> list(
      @PathVariable UUID hubId,
      @RequestParam(required = false) VehicleType type,
      Authentication caller) {
    var vehicles = listHubVehicles.list(hubId, type);
    if (isStaff(caller)) {
      return vehicles;
    }
    return vehicles.stream().map(HubVehicle::withoutReading).toList();
  }

  private static boolean isStaff(Authentication caller) {
    return caller.getAuthorities().stream()
        .map(GrantedAuthority::getAuthority)
        .anyMatch(role -> role.equals("ROLE_OPERATOR") || role.equals("ROLE_ADMIN"));
  }
}
