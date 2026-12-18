package com.riaride.maintenance.internal.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;

// Unit test (Surefire), RIA-3822: battery tickets and closing a battery ticket with a battery swap.
class MaintenanceTicketBatterySwapTest {

  private static final UUID VEHICLE = UUID.fromString("00000000-0000-0000-0000-0000000e0951");
  private static final UUID MESSAGE = UUID.fromString("00000000-0000-0000-0000-000000000951");
  private static final String BRUNO = "3f2b8c1e-5d4a-4e6f-9a7b-1c2d3e4f5a6b";
  private static final String CARLA = "8a9b0c1d-2e3f-4a5b-8c6d-7e8f9a0b1c2d";
  private static final Instant OPENED_AT = Instant.parse("2026-12-18T08:00:00Z");
  private static final Instant ASSIGNED_AT = Instant.parse("2026-12-18T08:30:00Z");
  private static final Instant RESOLVED_AT = Instant.parse("2026-12-18T09:00:00Z");
  private static final Duration SLA = Duration.ofHours(24);

  @Requirement("RIA-3822")
  @Test
  void shouldRecognizeTelemetryBatteryTicketAsBatteryTicket() {
    var ticket =
        MaintenanceTicket.openFromTelemetry(
            VEHICLE, MESSAGE, "BATTERY", "Battery fault", OPENED_AT, SLA);

    assertThat(ticket.isBatteryTicket()).isTrue();
    assertThat(ticket.getFaultCode()).isEqualTo("BATTERY");
    assertThat(ticket.isBatterySwapped()).isFalse();
  }

  @Requirement("RIA-3822")
  @Test
  void shouldRecognizeOperatorBatteryTicketAsBatteryTicket() {
    var ticket =
        MaintenanceTicket.openByOperator(
            VEHICLE, "Battery drained at hub", "BATTERY", OPENED_AT, SLA);

    assertThat(ticket.isBatteryTicket()).isTrue();
    assertThat(ticket.getFaultCode()).isEqualTo("BATTERY");
    assertThat(ticket.getSource()).isEqualTo(TicketSource.OPERATOR);
  }

  @Requirement("RIA-3822")
  @Test
  void shouldRejectUnsupportedOperatorFaultCode() {
    assertThatThrownBy(
            () -> MaintenanceTicket.openByOperator(VEHICLE, "Weird fault", "UNKNOWN", OPENED_AT, SLA))
        .isInstanceOf(InvalidTicketException.class);
  }

  @Requirement("RIA-3822")
  @Test
  void shouldCloseBatteryTicketWithBatterySwapAndOptionalNote() {
    var ticket =
        MaintenanceTicket.openByOperator(
            VEHICLE, "Battery drained", "BATTERY", OPENED_AT, SLA);
    ticket.assignTo(BRUNO, ASSIGNED_AT);

    ticket.closeWithBatterySwap(BRUNO, RESOLVED_AT, "  Installed fresh pack  ");

    assertThat(ticket.getStatus()).isEqualTo(TicketStatus.CLOSED);
    assertThat(ticket.getResolvedAt()).isEqualTo(RESOLVED_AT);
    assertThat(ticket.getResolutionNote()).isEqualTo("Installed fresh pack");
    assertThat(ticket.isBatterySwapped()).isTrue();
    assertThat(ticket.isOutOfSla()).isFalse();
  }

  @Requirement("RIA-3822")
  @Test
  void shouldMarkOutOfSlaWhenBatterySwapClosesAtOrAfterDeadline() {
    var ticket =
        MaintenanceTicket.openByOperator(
            VEHICLE, "Battery drained", "BATTERY", OPENED_AT, SLA);
    ticket.assignTo(BRUNO, ASSIGNED_AT);
    var deadline = OPENED_AT.plus(SLA);

    ticket.closeWithBatterySwap(BRUNO, deadline, null);

    assertThat(ticket.isOutOfSla()).isTrue();
    assertThat(ticket.getOutOfSlaAt()).isEqualTo(deadline);
  }

  @Requirement("RIA-3822")
  @Test
  void shouldRefuseBatterySwapOnANonBatteryTicket() {
    var ticket = MaintenanceTicket.openByOperator(VEHICLE, "Flat tyre", OPENED_AT, SLA);
    ticket.assignTo(BRUNO, ASSIGNED_AT);

    assertThatThrownBy(() -> ticket.closeWithBatterySwap(BRUNO, RESOLVED_AT, null))
        .isInstanceOf(NotABatteryTicketException.class);
    assertThat(ticket.getStatus()).isEqualTo(TicketStatus.OPEN);
    assertThat(ticket.isBatterySwapped()).isFalse();
  }

  @Requirement("RIA-3822")
  @Test
  void shouldRefuseBatterySwapByAnotherTechnician() {
    var ticket =
        MaintenanceTicket.openByOperator(
            VEHICLE, "Battery drained", "BATTERY", OPENED_AT, SLA);
    ticket.assignTo(BRUNO, ASSIGNED_AT);

    assertThatThrownBy(() -> ticket.closeWithBatterySwap(CARLA, RESOLVED_AT, null))
        .isInstanceOf(NotAssignedTechnicianException.class);
    assertThat(ticket.getStatus()).isEqualTo(TicketStatus.OPEN);
    assertThat(ticket.isBatterySwapped()).isFalse();
  }

  @Requirement("RIA-3822")
  @Test
  void shouldRefuseSecondBatterySwapOnAClosedTicket() {
    var ticket =
        MaintenanceTicket.openByOperator(
            VEHICLE, "Battery drained", "BATTERY", OPENED_AT, SLA);
    ticket.assignTo(BRUNO, ASSIGNED_AT);
    ticket.closeWithBatterySwap(BRUNO, RESOLVED_AT, null);

    assertThatThrownBy(
            () -> ticket.closeWithBatterySwap(BRUNO, RESOLVED_AT.plus(Duration.ofHours(1)), null))
        .isInstanceOf(TicketNotOpenException.class);
    assertThat(ticket.getResolvedAt()).isEqualTo(RESOLVED_AT);
  }
}
