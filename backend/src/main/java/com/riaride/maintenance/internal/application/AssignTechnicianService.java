package com.riaride.maintenance.internal.application;

import com.riaride.accounts.TechnicianDirectory;
import com.riaride.maintenance.internal.domain.MaintenanceTicket;
import com.riaride.maintenance.internal.persistence.MaintenanceTicketRepository;
import java.time.Clock;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionOperations;

// An operator or admin gives an open ticket to a technician (RIA-93). The checks run in a fixed
// order, so each error has one answer: the technician id's format (400), the ticket's existence
// without a lock (404), the technician with the accounts module (422, 503), then, under the
// ticket's row lock, that the ticket is still open (409). The technician check is an HTTP call to
// the identity provider, so it runs before the transaction starts and no row is locked during it.
@Service
public class AssignTechnicianService {

  private final MaintenanceTicketRepository tickets;
  private final TechnicianDirectory technicians;
  private final TransactionOperations transactions;
  private final Clock clock;

  public AssignTechnicianService(
      MaintenanceTicketRepository tickets,
      TechnicianDirectory technicians,
      TransactionOperations transactions,
      Clock clock) {
    this.tickets = tickets;
    this.technicians = technicians;
    this.transactions = transactions;
    this.clock = clock;
  }

  // Returns the ticket as stored. Throws InvalidTicketException for a malformed technician id,
  // TicketNotFoundException, NotATechnicianException, TechnicianDirectoryUnavailableException and
  // TicketNotOpenException; none of them changes the ticket.
  public MaintenanceTicket assign(UUID ticketId, String technicianId) {
    MaintenanceTicket.validTechnicianId(technicianId);
    if (!tickets.existsById(ticketId)) {
      throw new TicketNotFoundException();
    }
    if (!technicians.isTechnician(technicianId)) {
      throw new NotATechnicianException();
    }
    return transactions.execute(status -> {
      // The ticket may have been removed since it was checked: still a 404.
      var ticket = tickets.findByIdForUpdate(ticketId).orElseThrow(TicketNotFoundException::new);
      // Read once the row is locked, so a wait for a concurrent assignment counts. timestamptz
      // keeps microseconds: the answer shows the time as it is stored.
      ticket.assignTo(technicianId, clock.instant().truncatedTo(ChronoUnit.MICROS));
      return ticket;
    });
  }
}
