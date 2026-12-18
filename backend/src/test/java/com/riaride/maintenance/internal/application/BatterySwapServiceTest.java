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
import com.riaride.maintenance.internal.domain.InvalidTicketException;
import com.riaride.maintenance.internal.domain.MaintenanceTicket;
import com.riaride.maintenance.internal.domain.NotABatteryTicketException;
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

// Unit test (Surefire), RIA-3822: recording a battery swap locks the bike before the ticket,
// closes the battery ticket, sets the bike's battery to 100 % and returns the bike to service when
// no other open ticket keeps it out.
@ExtendWith(MockitoExtension.class)
class BatterySwapServiceTest {

  private static final Instant OPENED_AT = Instant.parse("2026-12-18T08:00:00Z");
  private static final Instant ASSIGNED_AT = Instant.parse("2026-12-18T08:30:00Z");
  private static final Instant NOW = Instant.parse("2026-12-18T10:00:00.123456789Z");
  private static final Instant NOW_AS_STORED = Instant.parse("2026-12-18T10:00:00.123456Z");
  private static final UUID TICKET = UUID.fromString("00000000-0000-0000-0000-0000000a3822");
  private static final UUID VEHICLE = UUID.fromString("00000000-0000-0000-0000-0000000e0951");
  private static final String BRUNO = "3f2b8c1e-5d4a-4e6f-9a7b-1c2d3e4f5a6b";
  private static final String CARLA = "8a9b0c1d-2e3f-4a5b-8c6d-7e8f9a0b1c2d";

  @Mock private MaintenanceTicketRepository tickets;

  @Mock private VehicleMaintenance fleet;

  private BatterySwapService service;

  @BeforeEach
  void setUp() {
    service = new BatterySwapService(tickets, fleet, Clock.fixed(NOW, ZoneOffset.UTC));
  }

  private MaintenanceTicket givenABatteryTicketAssignedToBruno() {
    var ticket =
        MaintenanceTicket.openByOperator(
            VEHICLE, "Battery drained", "BATTERY", OPENED_AT, Duration.ofHours(24));
    ticket.assignTo(BRUNO, ASSIGNED_AT);
    when(tickets.findVehicleIdById(TICKET)).thenReturn(Optional.of(VEHICLE));
    when(tickets.findByIdForUpdate(TICKET)).thenReturn(Optional.of(ticket));
    return ticket;
  }

  @Requirement("RIA-3822")
  @Test
  void shouldLockBikeThenSwapBatteryAndReturnBikeToService() {
    var ticket = givenABatteryTicketAssignedToBruno();
    when(tickets.existsByVehicleIdAndStatusAndIdNot(VEHICLE, TicketStatus.OPEN, ticket.getId()))
        .thenReturn(false);
    when(fleet.returnToService(VEHICLE)).thenReturn(ServiceReturn.BACK_IN_SERVICE);

    var closed = service.swapBattery(TICKET, BRUNO, "Swapped pack");

    assertThat(closed.getStatus()).isEqualTo(TicketStatus.CLOSED);
    assertThat(closed.getResolvedAt()).isEqualTo(NOW_AS_STORED);
    assertThat(closed.getResolutionNote()).isEqualTo("Swapped pack");
    assertThat(closed.isBatterySwapped()).isTrue();
    var order = inOrder(fleet, tickets);
    order.verify(fleet).lock(VEHICLE);
    order.verify(tickets).findByIdForUpdate(TICKET);
    order.verify(fleet).swapBattery(VEHICLE);
    order
        .verify(tickets)
        .existsByVehicleIdAndStatusAndIdNot(VEHICLE, TicketStatus.OPEN, ticket.getId());
    order.verify(fleet).returnToService(VEHICLE);
  }

  @Requirement("RIA-3822")
  @Test
  void shouldKeepBikeOutOfServiceWhileAnotherTicketIsOpen() {
    var ticket = givenABatteryTicketAssignedToBruno();
    when(tickets.existsByVehicleIdAndStatusAndIdNot(VEHICLE, TicketStatus.OPEN, ticket.getId()))
        .thenReturn(true);

    service.swapBattery(TICKET, BRUNO, null);

    verify(fleet).swapBattery(VEHICLE);
    verify(fleet, never()).returnToService(VEHICLE);
  }

  @Requirement("RIA-3822")
  @Test
  void shouldRefuseAnotherTechnicianWithoutSwappingBattery() {
    var ticket = givenABatteryTicketAssignedToBruno();

    assertThatThrownBy(() -> service.swapBattery(TICKET, CARLA, null))
        .isInstanceOf(NotAssignedTechnicianException.class);
    assertThat(ticket.getStatus()).isEqualTo(TicketStatus.OPEN);
    verify(fleet, never()).swapBattery(any());
    verify(fleet, never()).returnToService(any());
  }

  @Requirement("RIA-3822")
  @Test
  void shouldRefuseNonBatteryTicketWithoutSwappingBattery() {
    var ticket =
        MaintenanceTicket.openByOperator(
            VEHICLE, "Flat tyre", OPENED_AT, Duration.ofHours(24));
    ticket.assignTo(BRUNO, ASSIGNED_AT);
    when(tickets.findVehicleIdById(TICKET)).thenReturn(Optional.of(VEHICLE));
    when(tickets.findByIdForUpdate(TICKET)).thenReturn(Optional.of(ticket));

    assertThatThrownBy(() -> service.swapBattery(TICKET, BRUNO, null))
        .isInstanceOf(NotABatteryTicketException.class);
    assertThat(ticket.getStatus()).isEqualTo(TicketStatus.OPEN);
    verify(fleet, never()).swapBattery(any());
    verify(fleet, never()).returnToService(any());
  }

  @Requirement("RIA-3822")
  @Test
  void shouldRefuseAlreadyClosedBatteryTicketWithoutSwappingBattery() {
    var ticket = givenABatteryTicketAssignedToBruno();
    ticket.closeWithBatterySwap(BRUNO, ASSIGNED_AT.plus(Duration.ofHours(1)), null);

    assertThatThrownBy(() -> service.swapBattery(TICKET, BRUNO, null))
        .isInstanceOf(TicketNotOpenException.class);
    verify(fleet, never()).swapBattery(any());
    verify(fleet, never()).returnToService(any());
  }

  @Requirement("RIA-3822")
  @Test
  void shouldRefuseTooLongNoteBeforeTouchingTicketOrBike() {
    assertThatThrownBy(() -> service.swapBattery(TICKET, BRUNO, "x".repeat(501)))
        .isInstanceOf(InvalidTicketException.class);
    verifyNoInteractions(tickets, fleet);
  }

  @Requirement("RIA-3822")
  @Test
  void shouldReportUnknownTicket() {
    when(tickets.findVehicleIdById(TICKET)).thenReturn(Optional.empty());

    assertThatThrownBy(() -> service.swapBattery(TICKET, BRUNO, null))
        .isInstanceOf(TicketNotFoundException.class);
    verifyNoInteractions(fleet);
  }
}
