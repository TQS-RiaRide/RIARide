package com.riaride.maintenance.internal.application;

import com.riaride.fleet.HubOccupancies;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Reads the operator's fleet dashboard (RIA-120): the hubs' occupancy from the fleet module and the
 * open tickets from this one. Each read sees its own snapshot; the two are not one consistent view.
 */
@Service
public class FleetDashboardService {

  private final HubOccupancies hubOccupancies;
  private final TicketViews ticketViews;

  /** Creates the service with the fleet module's occupancy port and the ticket views. */
  public FleetDashboardService(HubOccupancies hubOccupancies, TicketViews ticketViews) {
    this.hubOccupancies = hubOccupancies;
    this.ticketViews = ticketViews;
  }

  /** Returns the dashboard as it is now. */
  @Transactional(readOnly = true)
  public FleetDashboard read() {
    return new FleetDashboard(hubOccupancies.all(), ticketViews.openTickets());
  }
}
