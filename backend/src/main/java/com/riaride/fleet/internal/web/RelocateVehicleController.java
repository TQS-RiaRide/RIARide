package com.riaride.fleet.internal.web;

import com.riaride.fleet.internal.application.RelocateVehicleService;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

// An operator moves a docked bike to another hub, to redistribute the fleet (RIA-133):
// PUT /api/v1/vehicles/{id}/hub with the hub to reach. Asking for the bike's own hub changes
// nothing, as PUT allows. SecurityConfiguration also restricts it to these roles, so another role
// gets 403 before the body is read.
@RestController
class RelocateVehicleController {

  private final RelocateVehicleService relocateVehicle;

  RelocateVehicleController(RelocateVehicleService relocateVehicle) {
    this.relocateVehicle = relocateVehicle;
  }

  @PutMapping("/api/v1/vehicles/{id}/hub")
  @PreAuthorize("hasAnyRole('OPERATOR', 'ADMIN')")
  VehicleResponse relocate(
      @PathVariable UUID id, @Valid @RequestBody RelocateVehicleRequest request) {
    return VehicleResponse.from(relocateVehicle.relocate(id, request.hubId()));
  }
}
