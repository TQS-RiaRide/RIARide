package com.riaride.maintenance.internal.application;

import com.riaride.fleet.FaultyVehicle;
import com.riaride.fleet.VehicleMaintenance;
import com.riaride.fleet.VehicleNotFoundException;
import com.riaride.fleet.VehicleRetiredException;
import com.riaride.maintenance.MaintenanceTicketOpened;
import com.riaride.maintenance.internal.domain.MaintenanceTicket;
import com.riaride.maintenance.internal.persistence.MaintenanceTicketRepository;
import java.time.Clock;
import java.time.temporal.ChronoUnit;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// A bike reports a fault over telemetry and a ticket is opened for it (RIA-97), like an operator's
// ticket (OpenTicketService, RIA-92): the bike leaves service, or is flagged until its trip ends,
// and the ticket is saved in the same transaction. One ticket per fault message id: a redelivered
// message opens nothing. The check comes before the bike is touched, so a repeat does not lock it;
// the unique constraint on the message id is the backstop if two instances race. A fault for an
// unknown or retired bike is logged and dropped: the simulator's demo fleet reports bikes that no
// operator has registered.
@Service
public class FaultTicketService {

  private static final Logger log = LoggerFactory.getLogger(FaultTicketService.class);

  private final VehicleMaintenance fleet;
  private final MaintenanceTicketRepository tickets;
  private final ApplicationEventPublisher events;
  private final MaintenanceProperties properties;
  private final Clock clock;

  public FaultTicketService(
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
          "Fault message {} for vehicle {} ignored: the vehicle is unknown or retired",
          faultMessageId,
          vehicleCode);
      return Optional.empty();
    }
    // timestamptz keeps microseconds: the ticket holds the times as they are stored.
    var now = clock.instant().truncatedTo(ChronoUnit.MICROS);
    var ticket =
        tickets.save(
            MaintenanceTicket.openFromTelemetry(
                vehicle.vehicleId(),
                faultMessageId,
                faultCode,
                description,
                now,
                properties.sla()));
    events.publishEvent(
        new MaintenanceTicketOpened(ticket.getId(), vehicle.vehicleId(), ticket.getOpenedAt()));
    return Optional.of(new OpenedTicket(ticket, vehicle.code(), vehicle.handling()));
  }
}
