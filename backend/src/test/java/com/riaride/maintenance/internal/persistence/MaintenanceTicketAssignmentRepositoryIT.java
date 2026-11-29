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
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

// Integration test (Failsafe): a ticket's technician and assignment time (RIA-93) on PostgreSQL in
// Testcontainers. The assignment is stored and read back; the ticket can be loaded with its row
// locked; and a technician's open tickets are read earliest deadline first, then by id, without
// the tickets of other technicians or of nobody.
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(TestcontainersConfiguration.class)
class MaintenanceTicketAssignmentRepositoryIT {

  private static final Instant OPENED_AT = Instant.parse("2026-11-30T08:00:00Z");
  private static final Instant ASSIGNED_AT = Instant.parse("2026-11-30T10:00:00Z");

  // Keycloak user ids of the RodaLeve technicians Bruno Costa and Carla Dias.
  private static final String BRUNO = "3f2b8c1e-5d4a-4e6f-9a7b-1c2d3e4f5a6b";
  private static final String CARLA = "8a9b0c1d-2e3f-4a5b-8c6d-7e8f9a0b1c2d";

  @Autowired private MaintenanceTicketRepository tickets;

  @Autowired private JdbcTemplate jdbc;

  @Autowired private EntityManager entityManager;

  private UUID vehicleId;

  @BeforeEach
  void bikeAtAHub() {
    var hubId = TestRows.touristSpot(jdbc, "Farol da Ria", 6);
    vehicleId = TestRows.vehicle(jdbc, "EB-501", "MAINTENANCE", hubId);
  }

  // A ticket opened at OPENED_AT and due after the SLA, assigned to the technician (or nobody).
  private MaintenanceTicket ticket(Duration sla, String technicianId) {
    var ticket = MaintenanceTicket.openByOperator(vehicleId, "Flat tyre", OPENED_AT, sla);
    if (technicianId != null) {
      ticket.assignTo(technicianId, ASSIGNED_AT);
    }
    return tickets.saveAndFlush(ticket);
  }

  @Requirement("RIA-93")
  @Test
  void shouldStoreTheTechnicianAndTheTimeOfTheAssignment() {
    var saved = ticket(Duration.ofHours(24), BRUNO);
    entityManager.clear();

    assertThat(tickets.findById(saved.getId()))
        .get()
        .satisfies(ticket -> {
          assertThat(ticket.getTechnicianId()).isEqualTo(BRUNO);
          assertThat(ticket.getAssignedAt()).isEqualTo(ASSIGNED_AT);
          assertThat(ticket.getStatus()).isEqualTo(TicketStatus.OPEN);
        });
  }

  @Requirement("RIA-93")
  @Test
  void shouldStoreAReassignmentOfALoadedTicket() {
    var saved = ticket(Duration.ofHours(24), BRUNO);
    entityManager.clear();

    var loaded = tickets.findByIdForUpdate(saved.getId()).orElseThrow();
    loaded.assignTo(CARLA, ASSIGNED_AT.plus(Duration.ofHours(1)));
    tickets.saveAndFlush(loaded);
    entityManager.clear();

    assertThat(
            jdbc.queryForMap(
                "select technician_id, assigned_at from maintenance_ticket where id = ?",
                saved.getId()))
        .containsEntry("technician_id", CARLA)
        .containsEntry("assigned_at", Timestamp.from(ASSIGNED_AT.plus(Duration.ofHours(1))));
  }

  @Requirement("RIA-93")
  @Test
  void shouldFindNoTicketToLockForAnUnknownId() {
    assertThat(tickets.findByIdForUpdate(UUID.randomUUID())).isEmpty();
  }

  @Requirement("RIA-93")
  @Test
  void shouldReadATechniciansOpenTicketsEarliestDeadlineFirst() {
    var dueLast = ticket(Duration.ofHours(26), BRUNO);
    var dueFirst = ticket(Duration.ofHours(22), BRUNO);
    var dueSecond = ticket(Duration.ofHours(24), BRUNO);
    ticket(Duration.ofHours(20), CARLA);
    ticket(Duration.ofHours(21), null);
    entityManager.clear();

    var open = tickets.findByTechnicianIdAndStatusOrderBySlaDueAtAscIdAsc(BRUNO, TicketStatus.OPEN);

    assertThat(open)
        .extracting(MaintenanceTicket::getId)
        .containsExactly(dueFirst.getId(), dueSecond.getId(), dueLast.getId());
  }

  // Equal deadlines keep the same order on every call: by id.
  @Requirement("RIA-93")
  @Test
  void shouldOrderTicketsWithTheSameDeadlineById() {
    var saved =
        List.of(
            ticket(Duration.ofHours(24), BRUNO),
            ticket(Duration.ofHours(24), BRUNO),
            ticket(Duration.ofHours(24), BRUNO));
    entityManager.clear();
    var byId =
        jdbc.queryForList(
            "select id from maintenance_ticket where technician_id = ? order by id",
            UUID.class,
            BRUNO);

    var open = tickets.findByTechnicianIdAndStatusOrderBySlaDueAtAscIdAsc(BRUNO, TicketStatus.OPEN);

    assertThat(saved).hasSize(3);
    assertThat(open).extracting(MaintenanceTicket::getId).containsExactlyElementsOf(byId);
  }

  @Requirement("RIA-93")
  @Test
  void shouldReadNoTicketsForATechnicianWithNone() {
    ticket(Duration.ofHours(24), BRUNO);

    assertThat(tickets.findByTechnicianIdAndStatusOrderBySlaDueAtAscIdAsc(CARLA, TicketStatus.OPEN))
        .isEmpty();
  }

  // ck_maintenance_ticket_assignment (V18): a ticket is assigned to someone at some time, or to
  // nobody, even if the domain is bypassed.
  @Requirement("RIA-93")
  @Test
  void shouldRejectATechnicianWithoutAnAssignmentTimeInTheDatabase() {
    assertThatThrownBy(() -> insertTicketAssignedTo(BRUNO, null))
        .isInstanceOf(DataIntegrityViolationException.class);
  }

  @Requirement("RIA-93")
  @Test
  void shouldRejectAnAssignmentTimeWithoutATechnicianInTheDatabase() {
    assertThatThrownBy(() -> insertTicketAssignedTo(null, ASSIGNED_AT))
        .isInstanceOf(DataIntegrityViolationException.class);
  }

  private void insertTicketAssignedTo(String technicianId, Instant assignedAt) {
    jdbc.update(
        """
        insert into maintenance_ticket
            (id, vehicle_id, source, status, description, opened_at, sla_due_at, technician_id,
             assigned_at)
        values (?, ?, 'OPERATOR', 'OPEN', 'Flat tyre', ?, ?, ?, ?)
        """,
        UUID.randomUUID(),
        vehicleId,
        Timestamp.from(OPENED_AT),
        Timestamp.from(OPENED_AT.plus(Duration.ofHours(24))),
        technicianId,
        assignedAt == null ? null : Timestamp.from(assignedAt));
  }

  // Removing the technician of an assigned ticket but keeping the time is refused too.
  @Requirement("RIA-93")
  @Test
  void shouldRejectClearingTheTechnicianButNotTheTimeInTheDatabase() {
    var ticket = ticket(Duration.ofHours(24), BRUNO);

    assertThatThrownBy(() ->
            jdbc.update(
                "update maintenance_ticket set technician_id = null where id = ?", ticket.getId()))
        .isInstanceOf(DataIntegrityViolationException.class);
  }
}
