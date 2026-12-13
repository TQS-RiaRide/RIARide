package com.riaride.maintenance.internal.web;

import com.riaride.fleet.HubOccupancyLevel;
import com.riaride.fleet.HubOccupancyView;
import com.riaride.maintenance.internal.application.FleetDashboard;
import java.util.List;
import java.util.UUID;

// The operator's fleet dashboard (RIA-120): every hub with its occupancy, and the open tickets as
// GET /api/v1/tickets returns them. hotel is null for a tourist spot.
record FleetDashboardResponse(
    List<HubOccupancyResponse> hubs, List<AssignedTicketResponse> openTickets) {

  record HubOccupancyResponse(
      UUID id,
      String name,
      String hotel,
      int capacity,
      int dockedBikes,
      int freeSlots,
      HubOccupancyLevel occupancy) {

    static HubOccupancyResponse from(HubOccupancyView view) {
      return new HubOccupancyResponse(
          view.hubId(),
          view.name(),
          view.hotelName(),
          view.capacity(),
          view.dockedBikes(),
          view.freeSlots(),
          view.level());
    }
  }

  static FleetDashboardResponse from(FleetDashboard dashboard) {
    return new FleetDashboardResponse(
        dashboard.hubs().stream().map(HubOccupancyResponse::from).toList(),
        dashboard.openTickets().stream().map(AssignedTicketResponse::from).toList());
  }
}
