package com.riaride.maintenance.internal.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.riaride.maintenance.RepairedTicket;
import com.riaride.maintenance.internal.persistence.MaintenanceTicketRepository;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

// Unit test (Surefire): the tickets closed in a period, for the time-to-repair and SLA KPIs
// (RIA-122). The service passes the period on and returns what the repository found.
@ExtendWith(MockitoExtension.class)
class RepairHistoryServiceTest {

  private static final Instant FROM = Instant.parse("2026-12-01T00:00:00Z");
  private static final Instant TO = Instant.parse("2027-01-01T00:00:00Z");

  @Mock private MaintenanceTicketRepository tickets;

  @Requirement("RIA-122")
  @Test
  void shouldGiveTheTicketsClosedInThePeriod() {
    var repaired =
        new RepairedTicket(
            UUID.randomUUID(),
            Instant.parse("2026-12-02T09:00:00Z"),
            Instant.parse("2026-12-02T15:00:00Z"),
            Instant.parse("2026-12-03T09:00:00Z"));
    when(tickets.repairedBetween(FROM, TO)).thenReturn(List.of(repaired));

    assertThat(new RepairHistoryService(tickets).repairedBetween(FROM, TO))
        .containsExactly(repaired);
  }
}
