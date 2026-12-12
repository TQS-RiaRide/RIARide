package com.riaride.maintenance.internal.application;

import com.riaride.accounts.TechnicianDirectory;
import com.riaride.maintenance.internal.domain.MaintenanceTicket;
import com.riaride.maintenance.internal.persistence.MaintenanceTicketRepository;
import java.time.Clock;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionOperations;

/**
 * Gives an open ticket to a technician, at an operator's or admin's request (RIA-93).
 *
 * <p>The checks run in a fixed order, so each error has one answer: the technician id's format
 * (400), the ticket's existence without a lock (404), the technician with the accounts module (422,
 * 503), then, under the ticket's row lock, that the ticket is still open (409). The technician
 * check is an HTTP call to the identity provider, so it runs before the transaction starts and no
 * row is locked during it.
 */
@Service
public class AssignTechnicianService {

  private final MaintenanceTicketRepository tickets;
  private final TechnicianDirectory technicians;
  private final TransactionOperations transactions;
  private final Clock clock;

  /** Creates the service with its collaborators. */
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

  /**
   * Assigns the ticket to the technician and returns it as stored.
   *
   * <p>Assigning the technician the ticket already has changes nothing. None of the exceptions
   * changes the ticket.
   *
   * @throws com.riaride.maintenance.internal.domain.InvalidTicketException when the technician id
   *     is not a canonical lowercase UUID
   * @throws TicketNotFoundException when no ticket has this id
   * @throws NotATechnicianException when the user is not an enabled technician
   * @throws com.riaride.accounts.TechnicianDirectoryUnavailableException when the identity provider
   *     cannot answer
   * @throws com.riaride.maintenance.internal.domain.TicketNotOpenException when the ticket is no
   *     longer open
   */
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
