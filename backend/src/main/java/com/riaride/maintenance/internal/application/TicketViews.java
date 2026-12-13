package com.riaride.maintenance.internal.application;

import com.riaride.fleet.VehicleCondition;
import com.riaride.fleet.VehicleMaintenance;
import com.riaride.maintenance.internal.domain.MaintenanceTicket;
import com.riaride.maintenance.internal.persistence.MaintenanceTicketRepository;
import java.util.List;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Reads tickets with the state of their bikes (RIA-93): the ticket just assigned, and a
 * technician's open tickets, earliest deadline first.
 *
 * <p>The bikes are read in one call to the fleet module, whatever the number of tickets.
 */
@Service
public class TicketViews {

  private final MaintenanceTicketRepository tickets;
  private final VehicleMaintenance fleet;

  /** Creates the service with its collaborators. */
  public TicketViews(MaintenanceTicketRepository tickets, VehicleMaintenance fleet) {
    this.tickets = tickets;
    this.fleet = fleet;
  }

  /** Returns the ticket with the current code and state of its bike. */
  @Transactional(readOnly = true)
  public TicketView of(MaintenanceTicket ticket) {
    return withVehicles(List.of(ticket)).getFirst();
  }

  /**
   * Returns the caller's own open tickets, earliest SLA deadline first, then by id.
   *
   * <p>The id is the token's subject, so no one reads another's list.
   */
  @Transactional(readOnly = true)
  public List<TicketView> openTicketsAssignedTo(String technicianId) {
    return withVehicles(tickets.findOpenByTechnicianId(technicianId));
  }

  /**
   * Lists every open ticket, earliest SLA deadline first, for the tickets page (RIA-95) and the
   * fleet dashboard (RIA-120).
   *
   * @return the open tickets with their bikes and out-of-SLA marks
   */
  @Transactional(readOnly = true)
  public List<TicketView> openTickets() {
    return withVehicles(tickets.findOpen());
  }

  /** Lists every closed ticket, the last one closed first (RIA-1145). */
  @Transactional(readOnly = true)
  public List<TicketView> closedTickets() {
    return withVehicles(tickets.findClosed());
  }

  /** Returns the caller's own closed tickets, the last one closed first (RIA-1145). */
  @Transactional(readOnly = true)
  public List<TicketView> closedTicketsOf(String technicianId) {
    return withVehicles(tickets.findClosedByTechnicianId(technicianId));
  }

  private List<TicketView> withVehicles(List<MaintenanceTicket> found) {
    if (found.isEmpty()) {
      return List.of();
    }
    var vehicleIds = found.stream().map(MaintenanceTicket::getVehicleId).distinct().toList();
    var vehicles =
        fleet.conditions(vehicleIds).stream()
            .collect(Collectors.toMap(VehicleCondition::vehicleId, Function.identity()));
    // A ticket's bike cannot be deleted (foreign key), so every ticket finds its bike.
    return found.stream()
        .map(ticket -> new TicketView(ticket, vehicles.get(ticket.getVehicleId())))
        .toList();
  }
}
