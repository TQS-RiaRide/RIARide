package com.riaride.maintenance.internal.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.riaride.TestRows;
import com.riaride.TestcontainersConfiguration;
import com.riaride.maintenance.internal.domain.MaintenanceTicket;
import com.riaride.maintenance.internal.domain.TicketStatus;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

// Integration test (Failsafe): a ticket opened from a telemetry fault (RIA-97) on PostgreSQL in
// Testcontainers. The fault message id is stored and found, the database allows one ticket per
// message, refuses a telemetry ticket without one and an operator ticket with one, even if the
// domain is bypassed, and still accepts the operator tickets of before. A bike has at most one open
// telemetry ticket per fault code.
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(TestcontainersConfiguration.class)
class MaintenanceTicketFaultRepositoryIT {

  private static final Instant NOW = Instant.parse("2026-12-06T08:00:00Z");

  @Autowired private MaintenanceTicketRepository tickets;

  @Autowired private JdbcTemplate jdbc;

  private UUID vehicleId;

  @BeforeEach
  void aBike() {
    var hubId = TestRows.touristSpot(jdbc, "Farol da Ria", 6);
    vehicleId = TestRows.vehicle(jdbc, "EB-971", "AVAILABLE", hubId);
  }

  private MaintenanceTicket telemetryTicket(UUID messageId) {
    return telemetryTicket(messageId, "BRAKES");
  }

  private MaintenanceTicket telemetryTicket(UUID messageId, String faultCode) {
    return MaintenanceTicket.openFromTelemetry(
        vehicleId, messageId, faultCode, "Brake pressure low", NOW, Duration.ofHours(24));
  }

  @Requirement("RIA-97")
  @Test
  void shouldStoreAndFindTelemetryTicketByMessageId() {
    var messageId = UUID.randomUUID();

    var saved = tickets.saveAndFlush(telemetryTicket(messageId));

    assertThat(tickets.existsByFaultMessageId(messageId)).isTrue();
    assertThat(tickets.existsByFaultMessageId(UUID.randomUUID())).isFalse();
    assertThat(
            jdbc.queryForObject(
                "select source from maintenance_ticket where id = ?", String.class, saved.getId()))
        .isEqualTo("TELEMETRY");
  }

  @Requirement("RIA-97")
  @Test
  void shouldRejectSecondTicketWithSameMessageId() {
    var messageId = UUID.randomUUID();
    tickets.saveAndFlush(telemetryTicket(messageId, "BRAKES"));

    // Another fault code, so only the message id's constraint is broken.
    assertThatThrownBy(() -> tickets.saveAndFlush(telemetryTicket(messageId, "LIGHTS")))
        .isInstanceOf(DataIntegrityViolationException.class)
        .hasMessageContaining("uq_maintenance_ticket_fault_message_id");
  }

  @Requirement("RIA-97")
  @Test
  void shouldFindOpenTelemetryTicketByBikeAndFaultCode() {
    tickets.saveAndFlush(telemetryTicket(UUID.randomUUID(), "BRAKES"));

    assertThat(
            tickets.existsByVehicleIdAndFaultCodeAndStatus(vehicleId, "BRAKES", TicketStatus.OPEN))
        .isTrue();
    assertThat(
            tickets.existsByVehicleIdAndFaultCodeAndStatus(vehicleId, "LIGHTS", TicketStatus.OPEN))
        .isFalse();
    assertThat(
            tickets.existsByVehicleIdAndFaultCodeAndStatus(
                vehicleId, "BRAKES", TicketStatus.CLOSED))
        .isFalse();
  }

  @Requirement("RIA-97")
  @Test
  void shouldRejectSecondOpenTicketForSameBikeAndFaultCode() {
    tickets.saveAndFlush(telemetryTicket(UUID.randomUUID(), "BRAKES"));

    assertThatThrownBy(() -> tickets.saveAndFlush(telemetryTicket(UUID.randomUUID(), "BRAKES")))
        .isInstanceOf(DataIntegrityViolationException.class)
        .hasMessageContaining("uq_maintenance_ticket_open_fault");
  }

  @Requirement("RIA-97")
  @Test
  void shouldAcceptNewTicketForFaultCodeWhoseTicketIsClosed() {
    var first = tickets.saveAndFlush(telemetryTicket(UUID.randomUUID(), "BRAKES"));
    jdbc.update(
        """
        update maintenance_ticket
        set status = 'CLOSED', resolved_at = opened_at, technician_id = ?, assigned_at = opened_at
        where id = ?
        """,
        "00000000-0000-0000-0000-0000000000a1",
        first.getId());

    tickets.saveAndFlush(telemetryTicket(UUID.randomUUID(), "BRAKES"));

    assertThat(
            jdbc.queryForObject(
                "select count(*) from maintenance_ticket where vehicle_id = ?",
                Integer.class,
                vehicleId))
        .isEqualTo(2);
  }

  // ck_maintenance_ticket_fault_message: a ticket has a fault message exactly when it is from
  // telemetry. Two tests, because a failed statement aborts the test's transaction.
  @Requirement("RIA-97")
  @Test
  void shouldRejectTelemetryTicketWithoutMessageId() {
    assertThatThrownBy(() -> insertTicket("TELEMETRY", null))
        .isInstanceOf(DataIntegrityViolationException.class)
        .hasMessageContaining("ck_maintenance_ticket_fault_message");
  }

  @Requirement("RIA-97")
  @Test
  void shouldRejectOperatorTicketWithMessageId() {
    assertThatThrownBy(() -> insertTicket("OPERATOR", UUID.randomUUID()))
        .isInstanceOf(DataIntegrityViolationException.class)
        .hasMessageContaining("ck_maintenance_ticket_fault_message");
  }

  @Requirement("RIA-97")
  @Test
  void shouldKeepExistingOperatorTickets() {
    insertTicket("OPERATOR", null);

    assertThat(
            jdbc.queryForObject(
                "select count(*) from maintenance_ticket where source = 'OPERATOR'", Integer.class))
        .isEqualTo(1);
  }

  private void insertTicket(String source, UUID faultMessageId) {
    jdbc.update(
        """
        insert into maintenance_ticket
            (id, vehicle_id, source, status, description, opened_at, sla_due_at, fault_message_id)
        values (?, ?, ?, 'OPEN', 'Flat tyre', ?, ?, cast(? as uuid))
        """,
        UUID.randomUUID(),
        vehicleId,
        source,
        Timestamp.from(NOW),
        Timestamp.from(NOW.plus(Duration.ofHours(24))),
        faultMessageId);
  }
}
