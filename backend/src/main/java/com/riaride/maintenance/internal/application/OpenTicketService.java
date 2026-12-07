package com.riaride.maintenance.internal.application;

import com.riaride.fleet.VehicleMaintenance;
import com.riaride.maintenance.MaintenanceTicketOpened;
import com.riaride.maintenance.internal.domain.InvalidTicketException;
import com.riaride.maintenance.internal.domain.MaintenanceTicket;
import com.riaride.maintenance.internal.persistence.MaintenanceTicketRepository;
import java.time.Clock;
import java.time.temporal.ChronoUnit;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Opens a ticket for a faulty bike, at an operator's request (RIA-92).
 *
 * <p>The bike leaves service (or is flagged until its trip ends) and the ticket is saved in one
 * transaction, so neither exists without the other. The ticket is due the SLA (24 hours) after it
 * is opened.
 */
@Service
public class OpenTicketService {

  private final VehicleMaintenance fleet;
  private final MaintenanceTicketRepository tickets;
  private final ApplicationEventPublisher events;
  private final MaintenanceProperties properties;
  private final Clock clock;

  /** Creates the service with its collaborators; the SLA comes from the properties. */
  public OpenTicketService(
      VehicleMaintenance fleet,
      MaintenanceTicketRepository tickets,
      ApplicationEventPublisher events,
      MaintenanceProperties properties,
      Clock clock) {
    this.fleet = fleet;
    this.tickets = tickets;
    this.events = events;
    this.properties = properties;
    this.clock = clock;
  }

  /**
   * Opens a ticket for the bike with this code and publishes a MaintenanceTicketOpened event.
   *
   * <p>Spaces around the code are ignored, and the fleet module compares it regardless of case. The
   * description is checked before the bike is touched, so an invalid request changes nothing.
   *
   * @param vehicleCode the bike's code, as the operator typed it
   * @param description the fault, 1 to {@link MaintenanceTicket#MAX_DESCRIPTION_LENGTH} characters
   *     once stripped
   * @return the stored ticket, with the bike's code and what the fleet did with the bike
   * @throws InvalidTicketException when the code is blank or the description is empty or too long
   * @throws com.riaride.fleet.VehicleNotFoundException when no bike has this code
   * @throws com.riaride.fleet.VehicleRetiredException when the bike is retired
   */
  @Transactional
  public OpenedTicket open(String vehicleCode, String description) {
    if (vehicleCode == null || vehicleCode.isBlank()) {
      throw new InvalidTicketException("vehicleCode", "A ticket needs the code of the bike.");
    }
    MaintenanceTicket.validDescription(description);
    // The operator may copy the code with spaces around it; codes never contain spaces.
    var vehicle = fleet.reportFault(vehicleCode.strip());
    // timestamptz keeps microseconds: the answer shows the times as they are stored.
    var now = clock.instant().truncatedTo(ChronoUnit.MICROS);
    var ticket =
        tickets.save(
            MaintenanceTicket.openByOperator(
                vehicle.vehicleId(), description, now, properties.sla()));
    events.publishEvent(
        new MaintenanceTicketOpened(ticket.getId(), vehicle.vehicleId(), ticket.getOpenedAt()));
    return new OpenedTicket(ticket, vehicle.code(), vehicle.handling());
  }
}
