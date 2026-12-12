package com.riaride.fleet.internal.web;

import com.riaride.fleet.internal.application.ListVehiclesService;
import com.riaride.fleet.internal.application.ListedVehicle;
import java.util.List;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

// Every registered vehicle, docked or not, for the operator's fleet dashboard (RIA-1139).
@RestController
class ListVehiclesController {

  private final ListVehiclesService listVehicles;

  ListVehiclesController(ListVehiclesService listVehicles) {
    this.listVehicles = listVehicles;
  }

  @GetMapping("/api/v1/vehicles")
  @PreAuthorize("hasAnyRole('OPERATOR', 'ADMIN')")
  List<ListedVehicle> listFleet() {
    return listVehicles.list();
  }
}
