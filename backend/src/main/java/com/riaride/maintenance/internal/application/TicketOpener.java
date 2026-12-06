package com.riaride.maintenance.internal.application;

import com.riaride.fleet.FaultyVehicle;
import com.riaride.maintenance.MaintenanceTicketOpened;
import com.riaride.maintenance.internal.domain.MaintenanceTicket;
import com.riaride.maintenance.internal.persistence.MaintenanceTicketRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.function.BiFunction;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;

// The part of opening a ticket that an operator (OpenTicketService, RIA-92) and a bike's fault
// report (FaultTicketService, RIA-97) share: take the time from the clock, save the ticket,
// announce
// it with MaintenanceTicketOpened and return it. Each caller supplies only how the ticket is built,
// so the two paths cannot drift apart. It joins the caller's transaction.
@Component
class TicketOpener {

  private final MaintenanceTicketRepository tickets;
  private final ApplicationEventPublisher events;
  private final MaintenanceProperties properties;
  private final Clock clock;

  TicketOpener(
      MaintenanceTicketRepository tickets,
      ApplicationEventPublisher events,
      MaintenanceProperties properties,
      Clock clock) {
    this.tickets = tickets;
    this.events = events;
    this.properties = properties;
    this.clock = clock;
  }

  OpenedTicket open(
      FaultyVehicle vehicle, BiFunction<Instant, Duration, MaintenanceTicket> newTicket) {
    // timestamptz keeps microseconds: the answer shows the times as they are stored.
    var now = clock.instant().truncatedTo(ChronoUnit.MICROS);
    var ticket = tickets.save(newTicket.apply(now, properties.sla()));
    events.publishEvent(
        new MaintenanceTicketOpened(ticket.getId(), vehicle.vehicleId(), ticket.getOpenedAt()));
    return new OpenedTicket(ticket, vehicle.code(), vehicle.handling());
  }
}
