package com.riaride.maintenance.internal.application;

import com.riaride.fleet.HubOccupancyView;
import java.util.List;

/**
 * What the operator's fleet dashboard shows (RIA-120): every hub with its occupancy, and the open
 * tickets, earliest SLA deadline first.
 */
public record FleetDashboard(List<HubOccupancyView> hubs, List<TicketView> openTickets) {}
