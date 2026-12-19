package com.riaride.maintenance.internal.application;

import com.riaride.maintenance.TicketPassLinks;
import com.riaride.maintenance.internal.domain.TicketStatus;
import com.riaride.maintenance.internal.persistence.MaintenanceTicketRepository;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// Links a ticket to the trip and pass of the guest who used its bike (RIA-114). The ticket's row is
// locked, so a link and a close of the same ticket are applied one after the other.
@Service
class TicketPassLinkService implements TicketPassLinks {

  private final MaintenanceTicketRepository tickets;

  TicketPassLinkService(MaintenanceTicketRepository tickets) {
    this.tickets = tickets;
  }

  @Override
  @Transactional
  public boolean link(UUID ticketId, UUID tripId, UUID passId) {
    return tickets
        .findByIdForUpdate(ticketId)
        .map(ticket -> ticket.linkToTrip(tripId, passId))
        .orElse(false);
  }

  @Override
  @Transactional(readOnly = true)
  public boolean hasOpenTicketLinkedTo(UUID passId) {
    return tickets.existsByPassIdAndStatus(passId, TicketStatus.OPEN);
  }
}
