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

// Reads tickets with the state of their bikes (RIA-93): the ticket just assigned, and a
// technician's open tickets, earliest deadline first. The bikes are read in one call to the fleet
// module, whatever the number of tickets.
@Service
public class TicketViews {

  private final MaintenanceTicketRepository tickets;
  private final VehicleMaintenance fleet;

  public TicketViews(MaintenanceTicketRepository tickets, VehicleMaintenance fleet) {
    this.tickets = tickets;
    this.fleet = fleet;
  }

  @Transactional(readOnly = true)
  public TicketView of(MaintenanceTicket ticket) {
    return withVehicles(List.of(ticket)).getFirst();
  }

  // The caller's own open tickets: the id is the token's subject, so no one reads another's list.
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
