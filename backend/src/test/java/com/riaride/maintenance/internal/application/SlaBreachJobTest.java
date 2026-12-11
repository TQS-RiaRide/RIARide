package com.riaride.maintenance.internal.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.riaride.FixedClockConfiguration;
import com.riaride.maintenance.internal.domain.MaintenanceTicket;
import com.riaride.maintenance.internal.persistence.MaintenanceTicketRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.support.TransactionOperations;

// Unit test (Surefire): the scheduled job that checks the SLA deadlines (RIA-95). A ticket still
// open at its 24-hour deadline, the exact deadline included, is marked out of SLA; a ticket closed
// in time never is. The query returns the ticket in every case, so the domain's own check under the
// ticket's row lock decides. One ticket that cannot be marked does not stop the others.
@ExtendWith(MockitoExtension.class)
class SlaBreachJobTest {

  private static final Instant OPENED_AT = FixedClockConfiguration.NOW;
  private static final Duration SLA = Duration.ofHours(24);
  private static final UUID VEHICLE = UUID.fromString("00000000-0000-0000-0000-0000000e0911");

  // Keycloak user id of the RodaLeve technician Bruno Costa.
  private static final String BRUNO = "3f2b8c1e-5d4a-4e6f-9a7b-1c2d3e4f5a6b";

  @Mock private MaintenanceTicketRepository tickets;

  private static MaintenanceTicket openTicket() {
    return MaintenanceTicket.openByOperator(VEHICLE, "Display does not turn on", OPENED_AT, SLA);
  }

  private SlaBreachJob jobAt(Duration afterOpening) {
    var clock = Clock.offset(Clock.fixed(OPENED_AT, ZoneOffset.UTC), afterOpening);
    return new SlaBreachJob(tickets, clock, TransactionOperations.withoutTransaction());
  }

  private void found(MaintenanceTicket... found) {
    when(tickets.findIdsOfOpenUnmarkedDueBy(any()))
        .thenReturn(List.of(found).stream().map(MaintenanceTicket::getId).toList());
    for (var ticket : found) {
      when(tickets.findByIdForUpdate(ticket.getId())).thenReturn(Optional.of(ticket));
    }
  }

  @Requirement("RIA-95")
  @ParameterizedTest(name = "{0} after opening, {1} marked")
  @CsvSource({"PT23H59M, 0", "PT24H, 1", "PT24H1M, 1"})
  void shouldMarkTicketOnlyFrom24Hours(Duration afterOpening, int expectedMarked) {
    var ticket = openTicket();
    found(ticket);

    var marked = jobAt(afterOpening).markOverdue();

    assertThat(marked).isEqualTo(expectedMarked);
    assertThat(ticket.isOutOfSla()).isEqualTo(expectedMarked == 1);
  }

  @Requirement("RIA-95")
  @Test
  void shouldQueryWithTheTimeOfTheRun() {
    var job = jobAt(Duration.ofHours(25));
    when(tickets.findIdsOfOpenUnmarkedDueBy(OPENED_AT.plus(Duration.ofHours(25))))
        .thenReturn(List.of());

    assertThat(job.markOverdue()).isZero();
  }

  @Requirement("RIA-95")
  @Test
  void shouldNeverMarkTicketClosedInTime() {
    var ticket = openTicket();
    ticket.assignTo(BRUNO, OPENED_AT.plusSeconds(60));
    ticket.close(BRUNO, OPENED_AT.plus(Duration.ofHours(23).plusMinutes(59)), null);
    found(ticket);

    var marked = jobAt(Duration.ofHours(25)).markOverdue();

    assertThat(marked).isZero();
    assertThat(ticket.isOutOfSla()).isFalse();
  }

  // The ticket was open when the ids were read, and closed in time before its lock was taken.
  @Requirement("RIA-95")
  @Test
  void shouldSkipTicketClosedBeforeItsLockIsTaken() {
    var ticket = openTicket();
    when(tickets.findIdsOfOpenUnmarkedDueBy(any())).thenReturn(List.of(ticket.getId()));
    when(tickets.findByIdForUpdate(ticket.getId()))
        .thenAnswer(invocation -> {
          ticket.assignTo(BRUNO, OPENED_AT.plusSeconds(60));
          ticket.close(BRUNO, OPENED_AT.plus(Duration.ofHours(23)), null);
          return Optional.of(ticket);
        });

    assertThat(jobAt(Duration.ofHours(24).plusMinutes(1)).markOverdue()).isZero();
    assertThat(ticket.isOutOfSla()).isFalse();
  }

  @Requirement("RIA-95")
  @Test
  void shouldSkipTicketAlreadyMarked() {
    var ticket = openTicket();
    var first = OPENED_AT.plus(SLA);
    ticket.markOutOfSla(first);
    found(ticket);

    assertThat(jobAt(Duration.ofHours(25)).markOverdue()).isZero();
    assertThat(ticket.getOutOfSlaAt()).isEqualTo(first);
  }

  @Requirement("RIA-95")
  @Test
  void shouldSkipTicketThatNoLongerExists() {
    var gone = UUID.fromString("00000000-0000-0000-0000-00000000f001");
    when(tickets.findIdsOfOpenUnmarkedDueBy(any())).thenReturn(List.of(gone));
    when(tickets.findByIdForUpdate(gone)).thenReturn(Optional.empty());

    assertThat(jobAt(Duration.ofHours(25)).markOverdue()).isZero();
  }

  @Requirement("RIA-95")
  @Test
  void shouldMarkTheOthersWhenOneTicketFails() {
    var failing = openTicket();
    var other = openTicket();
    when(tickets.findIdsOfOpenUnmarkedDueBy(any()))
        .thenReturn(List.of(failing.getId(), other.getId()));
    when(tickets.findByIdForUpdate(failing.getId()))
        .thenThrow(new IllegalStateException("lock timeout"));
    when(tickets.findByIdForUpdate(other.getId())).thenReturn(Optional.of(other));

    var marked = jobAt(Duration.ofHours(25)).markOverdue();

    assertThat(marked).isEqualTo(1);
    assertThat(failing.isOutOfSla()).isFalse();
    assertThat(other.isOutOfSla()).isTrue();
  }

  // timestamptz keeps microseconds: the stored mark is the time the answer shows.
  @Requirement("RIA-95")
  @Test
  void shouldUseTimeTruncatedToMicros() {
    var ticket = openTicket();
    found(ticket);

    jobAt(Duration.ofHours(25).plusNanos(123_456_789)).markOverdue();

    assertThat(ticket.getOutOfSlaAt())
        .isEqualTo(
            OPENED_AT
                .plus(Duration.ofHours(25).plusNanos(123_456_789))
                .truncatedTo(ChronoUnit.MICROS));
  }
}
