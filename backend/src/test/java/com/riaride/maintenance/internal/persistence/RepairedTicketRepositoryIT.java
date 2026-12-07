package com.riaride.maintenance.internal.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.riaride.TestRows;
import com.riaride.TestcontainersConfiguration;
import com.riaride.maintenance.RepairedTicket;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

// Integration test (Failsafe): the maintenance tickets closed in a period, with their SLA deadline,
// for availability against the SLA and time to repair (RIA-122).
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(TestcontainersConfiguration.class)
@Requirement("RIA-122")
class RepairedTicketRepositoryIT {

  private static final Instant FROM = Instant.parse("2026-11-01T00:00:00Z");
  private static final Instant TO = Instant.parse("2026-12-01T00:00:00Z");

  @Autowired private MaintenanceTicketRepository tickets;

  @Autowired private JdbcTemplate jdbc;

  private UUID bike;

  @BeforeEach
  void aBike() {
    bike = TestRows.vehicle(jdbc, "EB-KPI2", "AVAILABLE", null);
  }

  private void ticket(String openedAt, String resolvedAt) {
    TestRows.ticket(
        jdbc, bike, Instant.parse(openedAt), resolvedAt == null ? null : Instant.parse(resolvedAt));
  }

  @Test
  void shouldListTheTicketsClosedInThePeriodWheneverTheyOpened() {
    ticket("2026-10-31T12:00:00Z", "2026-11-01T00:00:00Z");
    ticket("2026-11-10T09:00:00Z", "2026-11-10T13:00:00Z");
    ticket("2026-11-30T20:00:00Z", "2026-11-30T23:59:59Z");

    assertThat(tickets.repairedBetween(FROM, TO))
        .extracting(RepairedTicket::resolvedAt)
        .containsExactlyInAnyOrder(
            Instant.parse("2026-11-01T00:00:00Z"),
            Instant.parse("2026-11-10T13:00:00Z"),
            Instant.parse("2026-11-30T23:59:59Z"));
  }

  @Test
  void shouldLeaveOutOpenTicketsAndTicketsClosedOutsideThePeriod() {
    ticket("2026-11-20T00:00:00Z", null);
    ticket("2026-10-20T00:00:00Z", "2026-10-31T23:59:59Z");
    ticket("2026-11-30T20:00:00Z", "2026-12-01T00:00:00Z");

    assertThat(tickets.repairedBetween(FROM, TO)).isEmpty();
  }

  @Test
  void shouldCarryTheBikeTimesAndDeadlineOfEachTicket() {
    ticket("2026-11-10T09:00:00Z", "2026-11-10T13:00:00Z");

    assertThat(tickets.repairedBetween(FROM, TO))
        .containsExactly(
            new RepairedTicket(
                bike,
                Instant.parse("2026-11-10T09:00:00Z"),
                Instant.parse("2026-11-10T13:00:00Z"),
                Instant.parse("2026-11-11T09:00:00Z")));
  }
}
