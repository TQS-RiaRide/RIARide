package com.riaride.maintenance.internal.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.riaride.TestRows;
import com.riaride.TestcontainersConfiguration;
import com.riaride.maintenance.internal.domain.MaintenanceTicket;
import com.riaride.maintenance.internal.domain.TicketStatus;
import jakarta.persistence.EntityManager;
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

// Integration test (Failsafe): a ticket linked to the trip and pass of the guest who used the bike
// (RIA-114) on PostgreSQL in Testcontainers. The link and the damage attributed to the guest are
// stored and read back; the deposit job finds a pass with an open linked ticket only; and the
// database refuses damage on a ticket linked to no pass, even if the domain is bypassed.
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(TestcontainersConfiguration.class)
class MaintenanceTicketPassLinkRepositoryIT {

  private static final Instant OPENED_AT = Instant.parse("2026-12-02T20:00:00Z");
  private static final Instant RESOLVED_AT = Instant.parse("2026-12-02T22:00:00Z");
  private static final UUID TRIP = UUID.fromString("00000000-0000-0000-0000-0000000f0001");
  private static final UUID PASS = UUID.fromString("00000000-0000-0000-0000-0000000b0001");

  // Keycloak user id of the RodaLeve technician Bruno Costa.
  private static final String BRUNO = "3f2b8c1e-5d4a-4e6f-9a7b-1c2d3e4f5a6b";

  @Autowired private MaintenanceTicketRepository tickets;

  @Autowired private JdbcTemplate jdbc;

  @Autowired private EntityManager entityManager;

  private UUID vehicleId;

  @BeforeEach
  void aBike() {
    var hubId = TestRows.touristSpot(jdbc, "Farol da Ria", 6);
    vehicleId = TestRows.vehicle(jdbc, "EB-914", "MAINTENANCE", hubId);
  }

  private MaintenanceTicket linkedTicket() {
    var ticket =
        MaintenanceTicket.openByOperator(vehicleId, "Frame bent", OPENED_AT, Duration.ofHours(24));
    ticket.assignTo(BRUNO, OPENED_AT.plusSeconds(60));
    ticket.linkToTrip(TRIP, PASS);
    return tickets.saveAndFlush(ticket);
  }

  @Requirement("RIA-114")
  @Test
  void shouldStoreTheLinkAndTheDamageAttributedToTheGuest() {
    var ticket = linkedTicket();
    ticket.close(BRUNO, RESOLVED_AT, null, true);
    tickets.saveAndFlush(ticket);
    entityManager.clear();

    assertThat(tickets.findById(ticket.getId()))
        .get()
        .satisfies(stored -> {
          assertThat(stored.getTripId()).isEqualTo(TRIP);
          assertThat(stored.getPassId()).isEqualTo(PASS);
          assertThat(stored.isDamageAttributed()).isTrue();
        });
  }

  @Requirement("RIA-114")
  @Test
  void shouldStoreATicketLinkedToNoGuestWithNoDamage() {
    var ticket =
        tickets.saveAndFlush(
            MaintenanceTicket.openByOperator(
                vehicleId, "Chain keeps slipping", OPENED_AT, Duration.ofHours(24)));
    entityManager.clear();

    assertThat(tickets.findById(ticket.getId()))
        .get()
        .satisfies(stored -> {
          assertThat(stored.getPassId()).isNull();
          assertThat(stored.isDamageAttributed()).isFalse();
        });
  }

  @Requirement("RIA-114")
  @Test
  void shouldFindAnOpenTicketLinkedToThePassUntilItIsClosed() {
    var ticket = linkedTicket();

    assertThat(tickets.existsByPassIdAndStatus(PASS, TicketStatus.OPEN)).isTrue();
    assertThat(tickets.existsByPassIdAndStatus(UUID.randomUUID(), TicketStatus.OPEN)).isFalse();

    ticket.close(BRUNO, RESOLVED_AT, null);
    tickets.saveAndFlush(ticket);

    assertThat(tickets.existsByPassIdAndStatus(PASS, TicketStatus.OPEN)).isFalse();
  }

  @Requirement("RIA-114")
  @Test
  void shouldRefuseDamageOnATicketLinkedToNoPassEvenIfTheDomainIsBypassed() {
    var ticket =
        tickets.saveAndFlush(
            MaintenanceTicket.openByOperator(
                vehicleId, "Chain keeps slipping", OPENED_AT, Duration.ofHours(24)));

    assertThatThrownBy(() ->
            jdbc.update(
                "update maintenance_ticket set damage_attributed = true where id = ?",
                ticket.getId()))
        .isInstanceOf(DataIntegrityViolationException.class);
  }
}
