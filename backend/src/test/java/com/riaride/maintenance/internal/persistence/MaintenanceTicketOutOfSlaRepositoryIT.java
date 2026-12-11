package com.riaride.maintenance.internal.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.riaride.TestRows;
import com.riaride.TestcontainersConfiguration;
import com.riaride.maintenance.internal.domain.MaintenanceTicket;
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
import org.springframework.jdbc.core.JdbcTemplate;

// Integration test (Failsafe): the out-of-SLA mark (RIA-95) on PostgreSQL in Testcontainers. The
// mark is stored and read back; SlaBreachJob finds the open tickets not yet marked whose deadline
// has been reached, the exact deadline included; and the dashboard lists the open tickets, earliest
// deadline first, then by id.
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(TestcontainersConfiguration.class)
class MaintenanceTicketOutOfSlaRepositoryIT {

  private static final Instant OPENED_AT = Instant.parse("2026-11-30T08:00:00Z");
  private static final Duration SLA = Duration.ofHours(24);

  // Keycloak user id of the RodaLeve technician Bruno Costa.
  private static final String BRUNO = "3f2b8c1e-5d4a-4e6f-9a7b-1c2d3e4f5a6b";

  @Autowired private MaintenanceTicketRepository tickets;

  @Autowired private JdbcTemplate jdbc;

  @Autowired private EntityManager entityManager;

  private UUID vehicleId;

  @BeforeEach
  void bikeInMaintenance() {
    var hubId = TestRows.touristSpot(jdbc, "Farol da Ria", 6);
    vehicleId = TestRows.vehicle(jdbc, "EB-911", "MAINTENANCE", hubId);
  }

  private MaintenanceTicket openTicket(Instant openedAt) {
    return tickets.saveAndFlush(
        MaintenanceTicket.openByOperator(vehicleId, "Display does not turn on", openedAt, SLA));
  }

  @Requirement("RIA-95")
  @Test
  void shouldStoreTheOutOfSlaMark() {
    var ticket = openTicket(OPENED_AT);
    var markedAt = OPENED_AT.plus(SLA).plus(Duration.ofMinutes(1));
    ticket.markOutOfSla(markedAt);
    tickets.saveAndFlush(ticket);
    entityManager.clear();

    assertThat(
            jdbc.queryForObject(
                "select out_of_sla_at from maintenance_ticket where id = ?",
                Timestamp.class,
                ticket.getId()))
        .isEqualTo(Timestamp.from(markedAt));
    assertThat(tickets.findById(ticket.getId()))
        .get()
        .satisfies(found -> assertThat(found.getOutOfSlaAt()).isEqualTo(markedAt));
  }

  @Requirement("RIA-95")
  @Test
  void shouldFindAnOpenTicketDueExactlyNow() {
    var due = openTicket(OPENED_AT);

    assertThat(tickets.findIdsOfOpenUnmarkedDueBy(OPENED_AT.plus(SLA)))
        .containsExactly(due.getId());
  }

  @Requirement("RIA-95")
  @Test
  void shouldNotFindATicketDueAMicrosecondLater() {
    openTicket(OPENED_AT);

    assertThat(tickets.findIdsOfOpenUnmarkedDueBy(OPENED_AT.plus(SLA).minusNanos(1000))).isEmpty();
  }

  @Requirement("RIA-95")
  @Test
  void shouldNotFindATicketAlreadyMarkedOrClosed() {
    var marked = openTicket(OPENED_AT);
    marked.markOutOfSla(OPENED_AT.plus(SLA));
    tickets.saveAndFlush(marked);
    var closed = openTicket(OPENED_AT);
    closed.assignTo(BRUNO, OPENED_AT.plusSeconds(60));
    closed.close(BRUNO, OPENED_AT.plus(Duration.ofHours(2)), null);
    tickets.saveAndFlush(closed);

    assertThat(tickets.findIdsOfOpenUnmarkedDueBy(OPENED_AT.plus(Duration.ofHours(30)))).isEmpty();
  }

  @Requirement("RIA-95")
  @Test
  void shouldListOnlyOpenTicketsEarliestDeadlineFirst() {
    var closed = openTicket(OPENED_AT.minus(Duration.ofHours(1)));
    closed.assignTo(BRUNO, OPENED_AT);
    closed.close(BRUNO, OPENED_AT.plus(Duration.ofHours(1)), null);
    tickets.saveAndFlush(closed);
    var later = openTicket(OPENED_AT.plus(Duration.ofHours(2)));
    var earlier = openTicket(OPENED_AT);

    assertThat(tickets.findOpen())
        .extracting(MaintenanceTicket::getId)
        .containsExactly(earlier.getId(), later.getId());
  }

  @Requirement("RIA-95")
  @Test
  void shouldOrderTicketsWithTheSameDeadlineById() {
    var first = openTicket(OPENED_AT);
    var second = openTicket(OPENED_AT);
    // PostgreSQL orders uuids byte by byte, as their lowercase text; UUID.compareTo does not.
    var expected =
        first.getId().toString().compareTo(second.getId().toString()) < 0 ? first : second;
    var other = expected == first ? second : first;

    assertThat(tickets.findOpen())
        .extracting(MaintenanceTicket::getId)
        .containsExactly(expected.getId(), other.getId());
  }
}
