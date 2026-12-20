package com.riaride.trips.internal.application;

import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.riaride.maintenance.MaintenanceTicketOpened;
import com.riaride.maintenance.TicketPassLinks;
import com.riaride.trips.internal.domain.Trip;
import com.riaride.trips.internal.domain.TripStatus;
import com.riaride.trips.internal.persistence.TripRepository;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

// Unit test (Surefire): a ticket opened for a bike is linked to the trip and pass of the guest who
// used it last (RIA-114), so the technician can attribute damage to that guest and the deposit
// waits for the ticket. Only a trip in progress, or one that ended within the last 24 hours,
// counts;
// a failed trip, or an older one, is not linked.
@ExtendWith(MockitoExtension.class)
class TicketTripLinkListenerTest {

  private static final Instant OPENED_AT = Instant.parse("2026-12-02T20:00:00Z");
  private static final UUID TICKET = UUID.fromString("00000000-0000-0000-0000-0000000a0941");
  private static final UUID VEHICLE = UUID.fromString("00000000-0000-0000-0000-0000000e0911");
  private static final UUID TRIP = UUID.fromString("00000000-0000-0000-0000-0000000f0001");
  private static final UUID PASS = UUID.fromString("00000000-0000-0000-0000-0000000b0001");

  @Mock private TripRepository trips;

  @Mock private TicketPassLinks links;

  private TicketTripLinkListener listener;

  @BeforeEach
  void setUp() {
    listener = new TicketTripLinkListener(trips, links);
  }

  private Trip latestTrip(TripStatus status, Instant endedAt) {
    var trip = mock(Trip.class);
    when(trip.getStatus()).thenReturn(status);
    if (status == TripStatus.IN_USE || status == TripStatus.ENDED) {
      // Not read for a trip too old to be linked.
      lenient().when(trip.getId()).thenReturn(TRIP);
      lenient().when(trip.getPassId()).thenReturn(PASS);
    }
    if (status == TripStatus.ENDED) {
      when(trip.getEndedAt()).thenReturn(endedAt);
    }
    when(trips.findByProblemTicketId(TICKET)).thenReturn(Optional.empty());
    when(trips.findFirstByVehicleIdAndStatusInOrderByRequestedAtDesc(
            VEHICLE, TicketTripLinkListener.LINKABLE_STATUSES))
        .thenReturn(Optional.of(trip));
    return trip;
  }

  private void ticketOpened() {
    listener.on(new MaintenanceTicketOpened(TICKET, VEHICLE, OPENED_AT));
  }

  @Requirement("RIA-114")
  @Test
  void shouldLinkGuestWhoReportedTheProblemEvenAfterAnotherGuestStartedRiding() {
    var guestATrip = mock(Trip.class);
    var guestATripId = UUID.fromString("00000000-0000-0000-0000-0000000f000a");
    var guestAPassId = UUID.fromString("00000000-0000-0000-0000-0000000b000a");
    when(guestATrip.getId()).thenReturn(guestATripId);
    when(guestATrip.getPassId()).thenReturn(guestAPassId);
    when(trips.findByProblemTicketId(TICKET)).thenReturn(Optional.of(guestATrip));

    ticketOpened();

    verify(links).link(TICKET, guestATripId, guestAPassId);
  }

  @Requirement("RIA-114")
  @Test
  void shouldLinkTheTripInProgress() {
    latestTrip(TripStatus.IN_USE, null);

    ticketOpened();

    verify(links).link(TICKET, TRIP, PASS);
  }

  // Boundary: a trip that ended exactly 24 hours before the ticket opened is still linked.
  @Requirement("RIA-114")
  @Test
  void shouldLinkATripThatEndedExactly24HoursBeforeTheTicket() {
    latestTrip(TripStatus.ENDED, OPENED_AT.minus(Duration.ofHours(24)));

    ticketOpened();

    verify(links).link(TICKET, TRIP, PASS);
  }

  @Requirement("RIA-114")
  @Test
  void shouldNotLinkATripThatEndedMoreThan24HoursBeforeTheTicket() {
    latestTrip(TripStatus.ENDED, OPENED_AT.minus(Duration.ofHours(24)).minusSeconds(1));

    ticketOpened();

    verifyNoInteractions(links);
  }

  @Requirement("RIA-114")
  @Test
  void shouldNotLinkATripThatNeverStarted() {
    latestTrip(TripStatus.FAILED, null);

    ticketOpened();

    verifyNoInteractions(links);
  }

  @Requirement("RIA-114")
  @Test
  void shouldNotLinkABikeThatNoGuestHasUsed() {
    when(trips.findByProblemTicketId(TICKET)).thenReturn(Optional.empty());
    when(trips.findFirstByVehicleIdAndStatusInOrderByRequestedAtDesc(
            VEHICLE, TicketTripLinkListener.LINKABLE_STATUSES))
        .thenReturn(Optional.empty());

    ticketOpened();

    verifyNoInteractions(links);
  }
}
