package com.riaride.maintenance.internal.web;

import com.riaride.maintenance.internal.application.FleetDashboardService;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

// The operator's fleet dashboard (RIA-120): GET /api/v1/fleet-dashboard, every hub with its
// occupancy and the open tickets. SecurityConfiguration also restricts it to operators and admins.
@RestController
class FleetDashboardController {

  private final FleetDashboardService dashboard;

  FleetDashboardController(FleetDashboardService dashboard) {
    this.dashboard = dashboard;
  }

  @GetMapping("/api/v1/fleet-dashboard")
  @PreAuthorize("hasAnyRole('OPERATOR', 'ADMIN')")
  FleetDashboardResponse read() {
    return FleetDashboardResponse.from(dashboard.read());
  }
}
