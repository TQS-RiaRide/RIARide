package com.riaride.trips.internal.application;

import com.riaride.maintenance.MaintenanceTicketOpened;
import com.riaride.maintenance.TicketPassLinks;
import com.riaride.trips.internal.domain.TripStatus;
import com.riaride.trips.internal.persistence.TripRepository;
import java.time.Duration;
import java.time.Instant;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionalEventListener;

// A ticket was opened for a bike (RIA-114): it is linked to the trip and pass of the guest who used
// the bike last, if that trip is in progress or ended within the last day, so the technician can
// attribute damage to that guest and the deposit waits for the ticket (architecture, section 5).
// maintenance cannot read trips, so trips tells it.
//
// It runs after the ticket's transaction commits, in a transaction of its own, like
// ReservationCancellationListener. If it fails, the ticket stays unlinked and the deposit is
// refunded as before; the failure is not retried.
@Component
class TicketTripLinkListener {

  // How long after a trip ended a new ticket for its bike may still concern the guest.
  static final Duration LINK_WINDOW = Duration.ofHours(24);

  private final TripRepository trips;
  private final TicketPassLinks links;

  TicketTripLinkListener(TripRepository trips, TicketPassLinks links) {
    this.trips = trips;
    this.links = links;
  }

  @TransactionalEventListener
  @Transactional(propagation = Propagation.REQUIRES_NEW)
  public void on(MaintenanceTicketOpened ticket) {
    trips
        .findFirstByVehicleIdOrderByRequestedAtDesc(ticket.vehicleId())
        .filter(trip -> isRecentEnough(trip.getStatus(), trip.getEndedAt(), ticket))
        .ifPresent(trip -> links.link(ticket.ticketId(), trip.getId(), trip.getPassId()));
  }

  private static boolean isRecentEnough(
      TripStatus status, Instant endedAt, MaintenanceTicketOpened ticket) {
    return switch (status) {
      case IN_USE -> true;
      case ENDED -> !endedAt.isBefore(ticket.openedAt().minus(LINK_WINDOW));
      case STARTING, FAILED -> false;
    };
  }
}
