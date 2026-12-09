package com.riaride.maintenance.internal.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.riaride.FixedClockConfiguration;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;

// Unit test (Surefire): a fault reported by a bike through telemetry opens a maintenance ticket
// with the same SLA deadline as an operator's ticket, and the fault code in its description
// (RIA-97).
class MaintenanceTicketFaultTest {

  private static final Instant NOW = FixedClockConfiguration.NOW;
  private static final Duration SLA = Duration.ofHours(24);
  private static final UUID VEHICLE = UUID.fromString("00000000-0000-0000-0000-0000000e0901");
  private static final UUID MESSAGE = UUID.fromString("00000000-0000-0000-0000-0000000e0902");

  @Requirement("RIA-97")
  @Test
  void shouldOpenTelemetryTicketDue24HoursLater() {
    var ticket =
        MaintenanceTicket.openFromTelemetry(VEHICLE, MESSAGE, "BRAKES", "Worn pads", NOW, SLA);

    assertThat(ticket.getSource()).isEqualTo(TicketSource.TELEMETRY);
    assertThat(ticket.getStatus()).isEqualTo(TicketStatus.OPEN);
    assertThat(ticket.getOpenedAt()).isEqualTo(NOW);
    assertThat(ticket.getSlaDueAt()).isEqualTo(NOW.plus(Duration.ofHours(24)));
    assertThat(ticket.getFaultMessageId()).isEqualTo(MESSAGE);
    assertThat(ticket.getFaultCode()).isEqualTo("BRAKES");
    assertThat(ticket.getTechnicianId()).isNull();
  }

  @Requirement("RIA-97")
  @Test
  void shouldDescribeTheFaultWithItsCode() {
    var ticket =
        MaintenanceTicket.openFromTelemetry(
            VEHICLE, MESSAGE, "BRAKES", "Brake lever does not respond", NOW, SLA);

    assertThat(ticket.getDescription()).isEqualTo("BRAKES: Brake lever does not respond");
  }

  @Requirement("RIA-97")
  @Test
  void shouldCutLongDescriptionTo500Characters() {
    var ticket =
        MaintenanceTicket.openFromTelemetry(VEHICLE, MESSAGE, "LIGHTS", "x".repeat(600), NOW, SLA);

    assertThat(ticket.getDescription()).hasSize(500).startsWith("LIGHTS: ");
  }

  @Requirement("RIA-97")
  @Test
  void shouldDescribeFaultWithBlankTextByItsCodeOnly() {
    var ticket = MaintenanceTicket.openFromTelemetry(VEHICLE, MESSAGE, "LOCK", "  ", NOW, SLA);

    assertThat(ticket.getDescription()).isEqualTo("LOCK");
  }

  @Requirement("RIA-97")
  @Test
  void shouldRejectTelemetryTicketWithoutMessageId() {
    assertThatThrownBy(
            () -> MaintenanceTicket.openFromTelemetry(VEHICLE, null, "LOCK", "Stuck", NOW, SLA))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Requirement("RIA-97")
  @Test
  void shouldLeaveOperatorTicketWithoutMessageId() {
    var ticket = MaintenanceTicket.openByOperator(VEHICLE, "Flat tyre", NOW, SLA);

    assertThat(ticket.getFaultMessageId()).isNull();
  }
}
