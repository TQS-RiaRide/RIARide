package com.riaride.maintenance.internal.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.riaride.fleet.ServiceReturn;
import com.riaride.fleet.VehicleMaintenance;
import com.riaride.maintenance.TicketResolved;
import com.riaride.maintenance.internal.domain.InvalidTicketException;
import com.riaride.maintenance.internal.domain.MaintenanceTicket;
import com.riaride.maintenance.internal.domain.NotAssignedTechnicianException;
import com.riaride.maintenance.internal.domain.TicketNotOpenException;
import com.riaride.maintenance.internal.domain.TicketStatus;
import com.riaride.maintenance.internal.persistence.MaintenanceTicketRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

// Unit test (Surefire): the technician assigned to a ticket closes it after the repair (RIA-94).
// The ticket is read with its row locked, closed at the time of the clock (truncated to the
// microseconds timestamptz keeps), and its bike returns to service through the fleet module, unless
// another open ticket of the bike still keeps it out. The bike's row is locked first, so that the
// decision is never made on a view another close or a new ticket is about to change. A refused
// close never changes the bike. The
// repository and the fleet module's VehicleMaintenance are the mocked boundaries.
@ExtendWith(MockitoExtension.class)
class CloseTicketServiceTest {

  private static final Instant OPENED_AT = Instant.parse("2026-11-30T08:00:00Z");
  private static final Instant ASSIGNED_AT = Instant.parse("2026-11-30T09:00:00Z");
  private static final Instant NOW = Instant.parse("2026-11-30T11:30:00.123456789Z");
  private static final Instant NOW_AS_STORED = Instant.parse("2026-11-30T11:30:00.123456Z");
  private static final UUID TICKET = UUID.fromString("00000000-0000-0000-0000-0000000a0941");
  private static final UUID VEHICLE = UUID.fromString("00000000-0000-0000-0000-0000000e0901");

  // Keycloak user ids of the RodaLeve technicians Bruno Costa and Carla Dias.
  private static final String BRUNO = "3f2b8c1e-5d4a-4e6f-9a7b-1c2d3e4f5a6b";
  private static final String CARLA = "8a9b0c1d-2e3f-4a5b-8c6d-7e8f9a0b1c2d";

  @Mock private MaintenanceTicketRepository tickets;

  @Mock private VehicleMaintenance fleet;

  @Mock private ApplicationEventPublisher events;

  private CloseTicketService service;

  @BeforeEach
  void setUp() {
    service = new CloseTicketService(tickets, fleet, events, Clock.fixed(NOW, ZoneOffset.UTC));
  }

  private MaintenanceTicket givenATicketAssignedToBruno() {
    var ticket =
        MaintenanceTicket.openByOperator(
            VEHICLE, "Chain keeps slipping", OPENED_AT, Duration.ofHours(24));
    ticket.assignTo(BRUNO, ASSIGNED_AT);
    when(tickets.findVehicleIdById(TICKET)).thenReturn(Optional.of(VEHICLE));
    when(tickets.findByIdForUpdate(TICKET)).thenReturn(Optional.of(ticket));
    return ticket;
  }

  // The bike's row is locked before the ticket's and before the other tickets are read, so that
  // no other close or newly opened ticket of the bike changes between the check and the decision.
  @Requirement("RIA-94")
  @Test
  void shouldLockTheBikeBeforeTheTicketAndBeforeReadingItsOtherTickets() {
    var ticket = givenATicketAssignedToBruno();
    when(tickets.existsByVehicleIdAndStatusAndIdNot(VEHICLE, TicketStatus.OPEN, ticket.getId()))
        .thenReturn(false);

    service.close(TICKET, BRUNO, null);

    var order = inOrder(fleet, tickets);
    order.verify(fleet).lock(VEHICLE);
    order.verify(tickets).findByIdForUpdate(TICKET);
    order
        .verify(tickets)
        .existsByVehicleIdAndStatusAndIdNot(VEHICLE, TicketStatus.OPEN, ticket.getId());
    order.verify(fleet).returnToService(VEHICLE);
  }

  @Requirement("RIA-94")
  @Test
  void shouldCloseTheTicketAtTheTimeOfTheClockAndReturnTheBikeToService() {
    var ticket = givenATicketAssignedToBruno();
    when(tickets.existsByVehicleIdAndStatusAndIdNot(VEHICLE, TicketStatus.OPEN, ticket.getId()))
        .thenReturn(false);
    when(fleet.returnToService(VEHICLE)).thenReturn(ServiceReturn.BACK_IN_SERVICE);

    var closed = service.close(TICKET, BRUNO, null);

    assertThat(closed.getStatus()).isEqualTo(TicketStatus.CLOSED);
    assertThat(closed.getResolvedAt()).isEqualTo(NOW_AS_STORED);
    verify(fleet).returnToService(VEHICLE);
  }

  // Opening a ticket for a bike already in maintenance adds a ticket (RIA-92), so a bike can have
  // several: it stays out of service until the last one is closed.
  @Requirement("RIA-94")
  @Test
  void shouldKeepTheBikeOutOfServiceWhileAnotherOfItsTicketsIsOpen() {
    var ticket = givenATicketAssignedToBruno();
    when(tickets.existsByVehicleIdAndStatusAndIdNot(VEHICLE, TicketStatus.OPEN, ticket.getId()))
        .thenReturn(true);

    var closed = service.close(TICKET, BRUNO, null);

    assertThat(closed.getStatus()).isEqualTo(TicketStatus.CLOSED);
    verify(fleet, never()).returnToService(VEHICLE);
  }

  @Requirement("RIA-94")
  @Test
  void shouldRefuseAnotherTechnicianWithoutTouchingTheBike() {
    var ticket = givenATicketAssignedToBruno();

    assertThatThrownBy(() -> service.close(TICKET, CARLA, null))
        .isInstanceOf(NotAssignedTechnicianException.class);
    assertThat(ticket.getStatus()).isEqualTo(TicketStatus.OPEN);
    verify(fleet, never()).returnToService(any());
  }

  @Requirement("RIA-94")
  @Test
  void shouldRefuseASecondCloseWithoutTouchingTheBike() {
    var ticket = givenATicketAssignedToBruno();
    ticket.close(BRUNO, ASSIGNED_AT.plus(Duration.ofHours(1)), null);

    assertThatThrownBy(() -> service.close(TICKET, BRUNO, null))
        .isInstanceOf(TicketNotOpenException.class);
    assertThat(ticket.getResolvedAt()).isEqualTo(ASSIGNED_AT.plus(Duration.ofHours(1)));
    verify(fleet, never()).returnToService(any());
  }

  @Requirement("RIA-94")
  @Test
  void shouldReportAnUnknownTicket() {
    when(tickets.findVehicleIdById(TICKET)).thenReturn(Optional.empty());

    assertThatThrownBy(() -> service.close(TICKET, BRUNO, null))
        .isInstanceOf(TicketNotFoundException.class);
    verifyNoInteractions(fleet);
  }

  // The ticket may be removed while the bike's lock is awaited: still a 404, and the bike is kept.
  @Requirement("RIA-94")
  @Test
  void shouldReportATicketRemovedWhileTheBikeWasLocked() {
    when(tickets.findVehicleIdById(TICKET)).thenReturn(Optional.of(VEHICLE));
    when(tickets.findByIdForUpdate(TICKET)).thenReturn(Optional.empty());

    assertThatThrownBy(() -> service.close(TICKET, BRUNO, null))
        .isInstanceOf(TicketNotFoundException.class);
    verify(fleet, never()).returnToService(any());
  }

  @Requirement("RIA-1145")
  @Test
  void shouldStoreTheResolutionNoteOfTheClose() {
    var ticket = givenATicketAssignedToBruno();

    service.close(TICKET, BRUNO, "Replaced the chain");

    assertThat(ticket.getResolutionNote()).isEqualTo("Replaced the chain");
  }

  // An invalid request is refused before anything is read or locked.
  @Requirement("RIA-1145")
  @Test
  void shouldRefuseATooLongNoteBeforeTouchingTheTicketOrTheBike() {
    assertThatThrownBy(() -> service.close(TICKET, BRUNO, "x".repeat(501)))
        .isInstanceOf(InvalidTicketException.class);

    verifyNoInteractions(tickets, fleet);
  }

  // RIA-114: a ticket linked to a guest's pass tells the passes module how it was resolved.
  private static final UUID TRIP = UUID.fromString("00000000-0000-0000-0000-0000000f0001");
  private static final UUID PASS = UUID.fromString("00000000-0000-0000-0000-0000000b0001");

  @Requirement("RIA-114")
  @Test
  void shouldPublishTheDamageAttributedToTheGuestOfTheLinkedPass() {
    var ticket = givenATicketAssignedToBruno();
    ticket.linkToTrip(TRIP, PASS);

    service.close(TICKET, BRUNO, "Frame bent", true);

    verify(events).publishEvent(new TicketResolved(ticket.getId(), PASS, true));
  }

  @Requirement("RIA-114")
  @Test
  void shouldPublishNoDamageWhenTheTechnicianAttributesNone() {
    var ticket = givenATicketAssignedToBruno();
    ticket.linkToTrip(TRIP, PASS);

    service.close(TICKET, BRUNO, null);

    verify(events).publishEvent(new TicketResolved(ticket.getId(), PASS, false));
  }

  @Requirement("RIA-114")
  @Test
  void shouldPublishNothingForATicketLinkedToNoPass() {
    givenATicketAssignedToBruno();

    service.close(TICKET, BRUNO, null);

    verifyNoInteractions(events);
  }

  @Requirement("RIA-114")
  @Test
  void shouldRefuseDamageOnATicketLinkedToNoPassAndPublishNothing() {
    var ticket = givenATicketAssignedToBruno();

    assertThatThrownBy(() -> service.close(TICKET, BRUNO, null, true))
        .isInstanceOf(InvalidTicketException.class);
    assertThat(ticket.getStatus()).isEqualTo(TicketStatus.OPEN);
    verifyNoInteractions(events);
  }
}
