package com.riaride.maintenance.internal.application;

import com.riaride.fleet.VehicleMaintenance;
import com.riaride.maintenance.TicketResolved;
import com.riaride.maintenance.internal.domain.MaintenanceTicket;
import com.riaride.maintenance.internal.domain.TicketStatus;
import com.riaride.maintenance.internal.persistence.MaintenanceTicketRepository;
import java.time.Clock;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Closes a ticket after the repair, at the request of its assigned technician, and returns its bike
 * to service (RIA-94).
 *
 * <p>The checks run in a fixed order, so each error has one answer: the ticket's existence (404),
 * then, under the row locks, that the caller is its technician (403) and that it is still open
 * (409).
 *
 * <p>The bike's row is locked first, through the fleet module, and the ticket's after it: a close,
 * a concurrent close of another ticket of the bike and a ticket being opened for it (which also
 * locks the bike first) are applied one after the other, so whether another ticket still keeps the
 * bike out of service is read once the others have committed. Two closes of one ticket are
 * serialized the same way: the second finds it closed and keeps the first resolution time. Every
 * flow takes the bike's row before a ticket's, so they never wait for each other.
 */
@Service
public class CloseTicketService {

  private final MaintenanceTicketRepository tickets;
  private final VehicleMaintenance fleet;
  private final ApplicationEventPublisher events;
  private final Clock clock;

  /** Creates the service with its collaborators. */
  public CloseTicketService(
      MaintenanceTicketRepository tickets,
      VehicleMaintenance fleet,
      ApplicationEventPublisher events,
      Clock clock) {
    this.tickets = tickets;
    this.fleet = fleet;
    this.events = events;
    this.clock = clock;
  }

  /**
   * Closes the ticket and returns it as stored; the bike returns to service when no other open
   * ticket keeps it out.
   *
   * <p>None of the exceptions changes the ticket or the bike.
   *
   * @param technicianId the Keycloak user id of the technician closing the ticket
   * @param resolutionNote what was repaired, or null for no note (RIA-1145)
   * @throws com.riaride.maintenance.internal.domain.InvalidTicketException when the note is not a
   *     valid resolution note, checked before anything is read
   * @throws TicketNotFoundException when no ticket has this id
   * @throws com.riaride.maintenance.internal.domain.NotAssignedTechnicianException when the ticket
   *     is not assigned to this technician
   * @throws com.riaride.maintenance.internal.domain.TicketNotOpenException when the ticket is
   *     already closed
   */
  @Transactional
  public MaintenanceTicket close(UUID ticketId, String technicianId, String resolutionNote) {
    return close(ticketId, technicianId, resolutionNote, false);
  }

  /**
   * Closes the ticket like {@link #close(UUID, String, String)}, and says whether the technician
   * attributes the damage to the guest whose pass the ticket is linked to (RIA-114).
   *
   * <p>A ticket linked to a pass publishes {@link TicketResolved} in the same transaction, so the
   * deposit is withheld together with the close, or neither happens.
   *
   * @param damageAttributed whether the guest is responsible for the damage
   * @throws com.riaride.maintenance.internal.domain.InvalidTicketException also when damage is
   *     attributed on a ticket linked to no pass
   */
  @Transactional
  public MaintenanceTicket close(
      UUID ticketId, String technicianId, String resolutionNote, boolean damageAttributed) {
    var note = MaintenanceTicket.validResolutionNote(resolutionNote);
    var vehicleId = tickets.findVehicleIdById(ticketId).orElseThrow(TicketNotFoundException::new);
    fleet.lock(vehicleId);
    // The ticket may have been removed while the bike's lock was awaited: still a 404.
    var ticket = tickets.findByIdForUpdate(ticketId).orElseThrow(TicketNotFoundException::new);
    // Read once the rows are locked; timestamptz keeps microseconds, so the answer shows the time
    // as it is stored.
    ticket.close(
        technicianId, clock.instant().truncatedTo(ChronoUnit.MICROS), note, damageAttributed);
    if (ticket.getPassId() != null) {
      events.publishEvent(new TicketResolved(ticket.getId(), ticket.getPassId(), damageAttributed));
    }
    if (!tickets.existsByVehicleIdAndStatusAndIdNot(
        ticket.getVehicleId(), TicketStatus.OPEN, ticket.getId())) {
      fleet.returnToService(ticket.getVehicleId());
    }
    return ticket;
  }
}
