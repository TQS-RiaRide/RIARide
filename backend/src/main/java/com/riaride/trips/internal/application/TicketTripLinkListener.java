package com.riaride.trips.internal.application;

import com.riaride.maintenance.MaintenanceTicketOpened;
import com.riaride.maintenance.TicketPassLinks;
import com.riaride.trips.internal.domain.TripStatus;
import com.riaride.trips.internal.persistence.TripRepository;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionalEventListener;

// A ticket was opened for a bike (RIA-114): if a guest reported the problem (RIA-3830), link the
// ticket to that guest's trip by problem_ticket_id so a later trip by another guest cannot take the
// blame. Otherwise link it to the latest IN_USE or ENDED trip (ignoring FAILED unlocks) if it is
// still in progress or ended within the last day. maintenance cannot read trips, so trips tells it.
//
// It runs after the ticket's transaction commits, in a transaction of its own, like
// ReservationCancellationListener. If it fails, the ticket stays unlinked and the deposit is
// refunded as before; the failure is not retried. The deposit job may also refund before the link
// is saved; attributing damage later is then refused with 409 Conflict (DepositAlreadySettled).
@Component
class TicketTripLinkListener {

  // How long after a trip ended a new ticket for its bike may still concern the guest.
  static final Duration LINK_WINDOW = Duration.ofHours(24);
  static final List<TripStatus> LINKABLE_STATUSES = List.of(TripStatus.IN_USE, TripStatus.ENDED);

  private final TripRepository trips;
  private final TicketPassLinks links;

  TicketTripLinkListener(TripRepository trips, TicketPassLinks links) {
    this.trips = trips;
    this.links = links;
  }

  @TransactionalEventListener
  @Transactional(propagation = Propagation.REQUIRES_NEW)
  public void on(MaintenanceTicketOpened ticket) {
    var reported = trips.findByProblemTicketId(ticket.ticketId());
    if (reported.isPresent()) {
      var trip = reported.get();
      links.link(ticket.ticketId(), trip.getId(), trip.getPassId());
      return;
    }
    trips
        .findFirstByVehicleIdAndStatusInOrderByRequestedAtDesc(
            ticket.vehicleId(), LINKABLE_STATUSES)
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
