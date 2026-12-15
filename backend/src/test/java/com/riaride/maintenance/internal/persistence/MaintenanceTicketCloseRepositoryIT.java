package com.riaride.maintenance.internal.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.riaride.TestRows;
import com.riaride.TestcontainersConfiguration;
import com.riaride.maintenance.internal.domain.MaintenanceTicket;
import com.riaride.maintenance.internal.domain.TicketStatus;
import jakarta.persistence.EntityManager;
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

// Integration test (Failsafe): a closed ticket (RIA-94) on PostgreSQL in Testcontainers. The
// resolution time is stored and read back; the database refuses a closed ticket without a
// resolution time, technician or a resolution before the opening, and an open ticket with one,
// even if the domain is bypassed; and the other open tickets of a bike are found, so that closing
// one does not return to service a bike another ticket still keeps out.
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(TestcontainersConfiguration.class)
class MaintenanceTicketCloseRepositoryIT {

  private static final Instant OPENED_AT = Instant.parse("2026-11-30T08:00:00Z");
  private static final Instant ASSIGNED_AT = Instant.parse("2026-11-30T09:00:00Z");
  private static final Instant RESOLVED_AT = Instant.parse("2026-11-30T11:30:00Z");

  // Keycloak user id of the RodaLeve technician Bruno Costa.
  private static final String BRUNO = "3f2b8c1e-5d4a-4e6f-9a7b-1c2d3e4f5a6b";

  @Autowired private MaintenanceTicketRepository tickets;

  @Autowired private JdbcTemplate jdbc;

  @Autowired private EntityManager entityManager;

  private UUID hubId;
  private UUID vehicleId;

  @BeforeEach
  void bikeInMaintenance() {
    hubId = TestRows.touristSpot(jdbc, "Farol da Ria", 6);
    vehicleId = TestRows.vehicle(jdbc, "EB-901", "MAINTENANCE", hubId);
  }

  private MaintenanceTicket assignedTicket(UUID vehicle) {
    var ticket =
        MaintenanceTicket.openByOperator(
            vehicle, "Chain keeps slipping", OPENED_AT, Duration.ofHours(24));
    ticket.assignTo(BRUNO, ASSIGNED_AT);
    return tickets.saveAndFlush(ticket);
  }

  private MaintenanceTicket closedTicket(UUID vehicle) {
    var ticket = assignedTicket(vehicle);
    ticket.close(BRUNO, RESOLVED_AT, null);
    return tickets.saveAndFlush(ticket);
  }

  @Requirement("RIA-94")
  @Test
  void shouldStoreTheClosedStatusAndTheResolutionTime() {
    var saved = closedTicket(vehicleId);
    entityManager.clear();

    assertThat(
            jdbc.queryForMap(
                "select status, resolved_at from maintenance_ticket where id = ?", saved.getId()))
        .containsEntry("status", "CLOSED")
        .containsEntry("resolved_at", Timestamp.from(RESOLVED_AT));
    assertThat(tickets.findById(saved.getId()))
        .get()
        .satisfies(ticket -> {
          assertThat(ticket.getStatus()).isEqualTo(TicketStatus.CLOSED);
          assertThat(ticket.getResolvedAt()).isEqualTo(RESOLVED_AT);
        });
  }

  @Requirement("RIA-94")
  @Test
  void shouldStoreAnOpenTicketWithoutAResolutionTime() {
    var saved = assignedTicket(vehicleId);
    entityManager.clear();

    assertThat(
            jdbc.queryForMap(
                "select status, resolved_at from maintenance_ticket where id = ?", saved.getId()))
        .containsEntry("status", "OPEN")
        .containsEntry("resolved_at", null);
  }

  @Requirement("RIA-94")
  @Test
  void shouldFindAnotherOpenTicketForTheSameBike() {
    var closing = assignedTicket(vehicleId);
    assignedTicket(vehicleId);

    assertThat(
            tickets.existsByVehicleIdAndStatusAndIdNot(
                vehicleId, TicketStatus.OPEN, closing.getId()))
        .isTrue();
  }

  // The ticket being closed, a closed ticket of the same bike and an open ticket of another bike
  // keep nothing out of service.
  @Requirement("RIA-94")
  @Test
  void shouldFindNoOtherOpenTicketWhenTheOthersAreClosedOrForAnotherBike() {
    var closing = assignedTicket(vehicleId);
    closedTicket(vehicleId);
    assignedTicket(TestRows.vehicle(jdbc, "EB-902", "MAINTENANCE", hubId));

    assertThat(
            tickets.existsByVehicleIdAndStatusAndIdNot(
                vehicleId, TicketStatus.OPEN, closing.getId()))
        .isFalse();
  }

  // ck_maintenance_ticket_resolution: a ticket is closed with a resolution time, or open without.
  @Requirement("RIA-94")
  @Test
  void shouldRejectAClosedTicketWithoutAResolutionTimeInTheDatabase() {
    assertThatThrownBy(() -> insertTicket("CLOSED", BRUNO, null))
        .isInstanceOf(DataIntegrityViolationException.class);
  }

  @Requirement("RIA-94")
  @Test
  void shouldRejectAnOpenTicketWithAResolutionTimeInTheDatabase() {
    assertThatThrownBy(() -> insertTicket("OPEN", BRUNO, RESOLVED_AT))
        .isInstanceOf(DataIntegrityViolationException.class);
  }

  // ck_maintenance_ticket_resolved_after_opened: the time to repair is never negative.
  @Requirement("RIA-94")
  @Test
  void shouldRejectAResolutionBeforeTheOpeningInTheDatabase() {
    assertThatThrownBy(() -> insertTicket("CLOSED", BRUNO, OPENED_AT.minusSeconds(1)))
        .isInstanceOf(DataIntegrityViolationException.class);
  }

  // ck_maintenance_ticket_closed_by_technician: only an assigned ticket can be closed.
  @Requirement("RIA-94")
  @Test
  void shouldRejectAClosedTicketAssignedToNobodyInTheDatabase() {
    assertThatThrownBy(() -> insertTicket("CLOSED", null, RESOLVED_AT))
        .isInstanceOf(DataIntegrityViolationException.class);
  }

  // The boundary: resolved at the very time it was opened.
  @Requirement("RIA-94")
  @Test
  void shouldAcceptAClosedTicketResolvedAtTheTimeItWasOpened() {
    insertTicket("CLOSED", BRUNO, OPENED_AT);

    assertThat(
            jdbc.queryForObject(
                "select count(*) from maintenance_ticket where status = 'CLOSED'", Integer.class))
        .isEqualTo(1);
  }

  private void insertTicket(String status, String technicianId, Instant resolvedAt) {
    jdbc.update(
        """
        insert into maintenance_ticket
            (id, vehicle_id, source, status, description, opened_at, sla_due_at, technician_id,
             assigned_at, resolved_at)
        values (?, ?, 'OPERATOR', ?, 'Flat tyre', ?, ?, ?, ?, ?)
        """,
        UUID.randomUUID(),
        vehicleId,
        status,
        Timestamp.from(OPENED_AT),
        Timestamp.from(OPENED_AT.plus(Duration.ofHours(24))),
        technicianId,
        technicianId == null ? null : Timestamp.from(OPENED_AT),
        resolvedAt == null ? null : Timestamp.from(resolvedAt));
  }
}
