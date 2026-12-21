package com.riaride.maintenance.internal.application;

import com.riaride.fleet.FaultyVehicle;
import com.riaride.fleet.VehicleMaintenance;
import com.riaride.fleet.VehicleNotFoundException;
import com.riaride.fleet.VehicleRetiredException;
import com.riaride.maintenance.internal.domain.MaintenanceTicket;
import com.riaride.maintenance.internal.domain.TicketStatus;
import com.riaride.maintenance.internal.persistence.MaintenanceTicketRepository;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * A bike reports a fault over telemetry and a ticket is opened for it (RIA-97), like an operator's
 * ticket (OpenTicketService, RIA-92): the bike leaves service, or is flagged until its trip ends,
 * and the ticket is saved in the same transaction. One ticket per fault message id: a redelivered
 * message opens nothing. The check comes before the bike is touched, so a repeat does not lock it;
 * a second check after the bike's lock covers two instances that race, and the unique constraint on
 * the message id is the last backstop. While the bike has an open ticket for the same fault code, a
 * new message opens nothing either: the simulator raises random faults, and a bike in maintenance
 * would otherwise gather a ticket for every repeat. That check needs the bike's id, so it comes
 * after the bike's lock; a partial unique index on open telemetry tickets is its backstop. A fault
 * for an unknown or retired bike is logged and dropped: the simulator's demo fleet reports bikes
 * that no operator has registered.
 */
@Service
public class FaultTicketService {

  private static final Logger log = LoggerFactory.getLogger(FaultTicketService.class);

  private final VehicleMaintenance fleet;
  private final MaintenanceTicketRepository tickets;
  private final TicketOpener opener;

  /**
   * Creates the service with the fleet's maintenance port, the ticket repository and the opener.
   */
  public FaultTicketService(
      VehicleMaintenance fleet, MaintenanceTicketRepository tickets, TicketOpener opener) {
    this.fleet = fleet;
    this.tickets = tickets;
    this.opener = opener;
  }

  /**
   * Opens a ticket for a fault reported by a bike, unless the message was already handled, the bike
   * has an open ticket for the same fault code, or the bike is unknown or retired.
   *
   * @return the opened ticket, or empty when nothing was opened
   */
  @Transactional
  public Optional<OpenedTicket> openForFault(
      String vehicleCode, UUID faultMessageId, String faultCode, String description) {
    if (tickets.existsByFaultMessageId(faultMessageId)) {
      log.debug("Fault message {} already has a ticket", faultMessageId);
      return Optional.empty();
    }
    FaultyVehicle vehicle;
    try {
      vehicle = fleet.reportFault(vehicleCode);
    } catch (VehicleNotFoundException | VehicleRetiredException refused) {
      log.warn(
          "Fault message {} for vehicle {} ignored: the vehicle is unknown or retired ({})",
          faultMessageId,
          vehicleCode,
          refused.getClass().getSimpleName());
      return Optional.empty();
    }
    // Another instance may have stored this message's ticket while this one waited for the bike's
    // lock. Read committed shows it now. reportFault may already have moved the bike to
    // maintenance in this transaction, which is the same change the first instance made, so
    // nothing needs undoing.
    if (tickets.existsByFaultMessageId(faultMessageId)) {
      log.debug("Fault message {} got a ticket from another instance", faultMessageId);
      return Optional.empty();
    }
    // The bike is already out of service (or flagged) for this open ticket, so reportFault changed
    // nothing that needs undoing.
    if (tickets.existsByVehicleIdAndFaultCodeAndStatus(
        vehicle.vehicleId(), faultCode, TicketStatus.OPEN)) {
      log.debug(
          "Vehicle {} already has an open ticket for fault {}; message {} opens none",
          vehicleCode,
          faultCode,
          faultMessageId);
      return Optional.empty();
    }
    return Optional.of(
        opener.open(
            vehicle,
            (now, sla) ->
                MaintenanceTicket.openFromTelemetry(
                    vehicle.vehicleId(), faultMessageId, faultCode, description, now, sla)));
  }
}
