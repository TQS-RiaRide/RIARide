package com.riaride.maintenance.internal.application;

import com.riaride.fleet.VehicleMaintenance;
import com.riaride.maintenance.internal.domain.MaintenanceTicket;
import com.riaride.maintenance.internal.domain.TicketStatus;
import com.riaride.maintenance.internal.persistence.MaintenanceTicketRepository;
import java.time.Clock;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// The technician assigned to a ticket closes it after the repair, and its bike returns to service
// (RIA-94). The checks run in a fixed order, so each error has one answer: the ticket's existence
// (404), then, under the ticket's row lock, that the caller is its technician (403) and that it is
// still open (409). Two closes of one ticket are serialized: the second finds it closed and keeps
// the first resolution time. The bike is changed through the fleet module in the same transaction,
// after the ticket, unless another open ticket of the bike still keeps it out of service. Opening a
// ticket locks only the vehicle, so the two cannot wait for each other's rows.
@Service
public class CloseTicketService {

  private final MaintenanceTicketRepository tickets;
  private final VehicleMaintenance fleet;
  private final Clock clock;

  public CloseTicketService(
      MaintenanceTicketRepository tickets, VehicleMaintenance fleet, Clock clock) {
    this.tickets = tickets;
    this.fleet = fleet;
    this.clock = clock;
  }

  // Returns the ticket as stored. Throws TicketNotFoundException, NotAssignedTechnicianException
  // and TicketNotOpenException; none of them changes the ticket or the bike.
  @Transactional
  public MaintenanceTicket close(UUID ticketId, String technicianId) {
    var ticket = tickets.findByIdForUpdate(ticketId).orElseThrow(TicketNotFoundException::new);
    // Read once the row is locked; timestamptz keeps microseconds, so the answer shows the time
    // as it is stored.
    ticket.close(technicianId, clock.instant().truncatedTo(ChronoUnit.MICROS));
    if (!tickets.existsByVehicleIdAndStatusAndIdNot(
        ticket.getVehicleId(), TicketStatus.OPEN, ticket.getId())) {
      fleet.returnToService(ticket.getVehicleId());
    }
    return ticket;
  }
}
