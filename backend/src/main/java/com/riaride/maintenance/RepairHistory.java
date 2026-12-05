package com.riaride.maintenance;

import java.time.Instant;
import java.util.List;

// Public API of the maintenance module for the backoffice's service KPIs (RIA-122).
public interface RepairHistory {

  // The tickets opened before to and not resolved before from, open ones included.
  List<TicketPeriod> ticketsOverlapping(Instant from, Instant to);
}
