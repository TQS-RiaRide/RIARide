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

/**
 * Records a battery swap on an open battery ticket at the request of its assigned technician
 * (RIA-3822).
 *
 * <p>Sets the bike's battery to 100 % through the fleet module, closes the ticket and returns the
 * bike to service when no other open ticket keeps it out. Uses the same locking order as {@link
 * CloseTicketService} (bike row first, then ticket row) so concurrent closes and opens serialize
 * without deadlocks.
 */
@Service
public class BatterySwapService {

  private final MaintenanceTicketRepository tickets;
  private final VehicleMaintenance fleet;
  private final Clock clock;

  /** Creates the service with its collaborators. */
  public BatterySwapService(
      MaintenanceTicketRepository tickets, VehicleMaintenance fleet, Clock clock) {
    this.tickets = tickets;
    this.fleet = fleet;
    this.clock = clock;
  }

  /**
   * Records a battery swap, closes the ticket and returns it as stored.
   *
   * <p>None of the exceptions changes the ticket or the bike.
   *
   * @param ticketId the ticket id
   * @param technicianId the Keycloak user id of the technician recording the swap
   * @param resolutionNote optional note on the swap, at most 500 characters
   * @throws com.riaride.maintenance.internal.domain.InvalidTicketException when the note is invalid
   * @throws TicketNotFoundException when no ticket has this id
   * @throws com.riaride.maintenance.internal.domain.NotAssignedTechnicianException when the ticket
   *     is not assigned to this technician
   * @throws com.riaride.maintenance.internal.domain.TicketNotOpenException when the ticket is
   *     already closed
   * @throws com.riaride.maintenance.internal.domain.NotABatteryTicketException when the ticket is
   *     not a battery ticket
   * @throws com.riaride.fleet.VehicleRetiredException when the bike is retired
   */
  @Transactional
  public MaintenanceTicket swapBattery(UUID ticketId, String technicianId, String resolutionNote) {
    var note = MaintenanceTicket.validResolutionNote(resolutionNote);
    var vehicleId = tickets.findVehicleIdById(ticketId).orElseThrow(TicketNotFoundException::new);
    fleet.lock(vehicleId);
    var ticket = tickets.findByIdForUpdate(ticketId).orElseThrow(TicketNotFoundException::new);
    ticket.closeWithBatterySwap(technicianId, clock.instant().truncatedTo(ChronoUnit.MICROS), note);
    fleet.swapBattery(ticket.getVehicleId());
    if (!tickets.existsByVehicleIdAndStatusAndIdNot(
        ticket.getVehicleId(), TicketStatus.OPEN, ticket.getId())) {
      fleet.returnToService(ticket.getVehicleId());
    }
    return ticket;
  }
}
