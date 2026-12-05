package com.riaride.maintenance.internal.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.riaride.TestRows;
import com.riaride.TestcontainersConfiguration;
import com.riaride.maintenance.TicketPeriod;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

// Integration test (Failsafe): the maintenance tickets whose time out of service overlaps a period,
// for availability and time to repair (RIA-122).
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(TestcontainersConfiguration.class)
@Requirement("RIA-122")
class TicketPeriodRepositoryIT {

  private static final Instant FROM = Instant.parse("2026-09-30T23:00:00Z");
  private static final Instant TO = Instant.parse("2026-11-01T00:00:00Z");

  @Autowired private MaintenanceTicketRepository tickets;

  @Autowired private JdbcTemplate jdbc;

  private UUID bike;

  @BeforeEach
  void aBike() {
    bike = TestRows.vehicle(jdbc, "EB-KPI2", "AVAILABLE", null);
  }

  private UUID ticket(String openedAt, String resolvedAt) {
    return TestRows.ticket(
        jdbc, bike, Instant.parse(openedAt), resolvedAt == null ? null : Instant.parse(resolvedAt));
  }

  @Test
  void shouldListTheTicketsOverlappingThePeriod() {
    ticket("2026-09-28T00:00:00Z", "2026-10-02T00:00:00Z");
    ticket("2026-10-10T00:00:00Z", "2026-10-11T00:00:00Z");
    ticket("2026-10-31T00:00:00Z", null);
    ticket("2026-09-01T00:00:00Z", null);

    assertThat(tickets.periodsOverlapping(FROM, TO))
        .extracting(TicketPeriod::openedAt)
        .containsExactlyInAnyOrder(
            Instant.parse("2026-09-28T00:00:00Z"),
            Instant.parse("2026-10-10T00:00:00Z"),
            Instant.parse("2026-10-31T00:00:00Z"),
            Instant.parse("2026-09-01T00:00:00Z"));
  }

  @Test
  void shouldLeaveOutTicketsResolvedBeforeOrOpenedAfterThePeriod() {
    ticket("2026-09-01T00:00:00Z", "2026-09-30T22:59:59Z");
    ticket("2026-11-01T00:00:00Z", null);

    assertThat(tickets.periodsOverlapping(FROM, TO)).isEmpty();
  }

  @Test
  void shouldCarryTheBikeAndResolutionOfEachTicket() {
    ticket("2026-10-10T00:00:00Z", "2026-10-11T00:00:00Z");

    assertThat(tickets.periodsOverlapping(FROM, TO))
        .containsExactly(
            new TicketPeriod(
                bike,
                Instant.parse("2026-10-10T00:00:00Z"),
                Instant.parse("2026-10-11T00:00:00Z")));
  }
}
