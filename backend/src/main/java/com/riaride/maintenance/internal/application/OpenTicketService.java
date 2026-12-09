package com.riaride.maintenance.internal.application;

import com.riaride.fleet.VehicleMaintenance;
import com.riaride.maintenance.internal.domain.InvalidTicketException;
import com.riaride.maintenance.internal.domain.MaintenanceTicket;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// An operator opens a ticket for a faulty bike (RIA-92). The bike leaves service (or is flagged
// until its trip ends) and the ticket is saved in one transaction, so neither exists without the
// other. The ticket is due the SLA (24 hours) after it is opened.
@Service
public class OpenTicketService {

  private final VehicleMaintenance fleet;
  private final TicketOpener opener;

  public OpenTicketService(VehicleMaintenance fleet, TicketOpener opener) {
    this.fleet = fleet;
    this.opener = opener;
  }

  @Transactional
  public OpenedTicket open(String vehicleCode, String description) {
    if (vehicleCode == null || vehicleCode.isBlank()) {
      throw new InvalidTicketException("vehicleCode", "A ticket needs the code of the bike.");
    }
    MaintenanceTicket.validDescription(description);
    // The operator may copy the code with spaces around it; codes never contain spaces.
    var vehicle = fleet.reportFault(vehicleCode.strip());
    return opener.open(
        vehicle,
        (now, sla) -> MaintenanceTicket.openByOperator(vehicle.vehicleId(), description, now, sla));
  }
}
