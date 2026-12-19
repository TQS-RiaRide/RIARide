package com.riaride.maintenance.internal.application;

import com.riaride.fleet.VehicleMaintenance;
import com.riaride.maintenance.GuestProblemReports;
import com.riaride.maintenance.internal.domain.InvalidTicketException;
import com.riaride.maintenance.internal.domain.MaintenanceTicket;
import java.util.UUID;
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
public class OpenTicketService implements GuestProblemReports {

  private final VehicleMaintenance fleet;
  private final TicketOpener opener;

  /** Creates the service with the fleet's maintenance port and the opener that creates tickets. */
  public OpenTicketService(VehicleMaintenance fleet, TicketOpener opener) {
    this.fleet = fleet;
    this.opener = opener;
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
    return open(vehicleCode, description, null);
  }

  /**
   * Opens a ticket for the bike with this code, optionally marked as a battery ticket (RIA-3822).
   *
   * @param vehicleCode the bike's code, as the operator typed it
   * @param description the fault, 1 to {@link MaintenanceTicket#MAX_DESCRIPTION_LENGTH} characters
   *     once stripped
   * @param faultCode optional fault code ({@code null}, blank, or {@code "BATTERY"})
   * @return the stored ticket, with the bike's code and what the fleet did with the bike
   * @throws InvalidTicketException when any field is invalid
   * @throws com.riaride.fleet.VehicleNotFoundException when no bike has this code
   * @throws com.riaride.fleet.VehicleRetiredException when the bike is retired
   */
  @Transactional
  public OpenedTicket open(String vehicleCode, String description, String faultCode) {
    if (vehicleCode == null || vehicleCode.isBlank()) {
      throw new InvalidTicketException("vehicleCode", "A ticket needs the code of the bike.");
    }
    MaintenanceTicket.validDescription(description);
    var validCode = MaintenanceTicket.validOperatorFaultCode(faultCode);
    // The operator may copy the code with spaces around it; codes never contain spaces.
    var vehicle = fleet.reportFault(vehicleCode.strip());
    return opener.open(
        vehicle,
        (now, sla) ->
            MaintenanceTicket.openByOperator(
                vehicle.vehicleId(), description, validCode, now, sla));
  }

  /**
   * Opens a ticket for a problem a guest reports with the bike of their trip (RIA-133).
   *
   * <p>Like {@link #open}, the description is checked before the bike is touched.
   *
   * @throws InvalidTicketException when the description is empty or too long once stripped
   * @throws com.riaride.fleet.VehicleNotFoundException when no bike has this code
   * @throws com.riaride.fleet.VehicleRetiredException when the bike is retired
   */
  @Override
  @Transactional
  public UUID reportByGuest(String vehicleCode, String description) {
    MaintenanceTicket.validDescription(description);
    var vehicle = fleet.reportFault(vehicleCode.strip());
    return opener
        .open(
            vehicle,
            (now, sla) -> MaintenanceTicket.openByGuest(vehicle.vehicleId(), description, now, sla))
        .ticket()
        .getId();
  }
}
