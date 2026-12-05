package com.riaride.maintenance.internal.application;

import com.riaride.maintenance.RepairHistory;
import com.riaride.maintenance.TicketPeriod;
import com.riaride.maintenance.internal.persistence.MaintenanceTicketRepository;
import java.time.Instant;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// Reads the tickets for the backoffice's service KPIs (RIA-122).
@Service
class RepairHistoryService implements RepairHistory {

  private final MaintenanceTicketRepository tickets;

  RepairHistoryService(MaintenanceTicketRepository tickets) {
    this.tickets = tickets;
  }

  @Override
  @Transactional(readOnly = true)
  public List<TicketPeriod> ticketsOverlapping(Instant from, Instant to) {
    return tickets.periodsOverlapping(from, to);
  }
}
