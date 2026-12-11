package com.riaride.maintenance.internal.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.riaride.FixedClockConfiguration;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

// Unit test (Surefire): a ticket still open when its 24-hour SLA deadline is reached is out of SLA
// (RIA-95), from the exact moment of the deadline (Product Owner decision). The mark is set once
// and kept. A ticket closed in time is never marked; one closed at or after its deadline is marked
// when it is closed, if the job has not marked it yet.
class MaintenanceTicketSlaTest {

  private static final Instant OPENED_AT = FixedClockConfiguration.NOW;
  private static final UUID VEHICLE = UUID.fromString("00000000-0000-0000-0000-0000000e0911");

  // Keycloak user id of the RodaLeve technician Bruno Costa.
  private static final String BRUNO = "3f2b8c1e-5d4a-4e6f-9a7b-1c2d3e4f5a6b";

  private static MaintenanceTicket openTicket() {
    return MaintenanceTicket.openByOperator(
        VEHICLE, "Display does not turn on", OPENED_AT, Duration.ofHours(24));
  }

  private static MaintenanceTicket ticketAssignedToBruno() {
    var ticket = openTicket();
    ticket.assignTo(BRUNO, OPENED_AT.plus(Duration.ofMinutes(5)));
    return ticket;
  }

  @Requirement("RIA-95")
  @Test
  void shouldOpenATicketThatIsNotOutOfSla() {
    var ticket = openTicket();

    assertThat(ticket.isOutOfSla()).isFalse();
    assertThat(ticket.getOutOfSlaAt()).isNull();
  }

  @Requirement("RIA-95")
  @ParameterizedTest(name = "{0} after opening, marked: {1}")
  @CsvSource({"PT23H59M, false", "PT24H, true", "PT24H1M, true"})
  void shouldMarkOpenTicketOnlyFromItsDeadline(Duration afterOpening, boolean expectedMarked) {
    var ticket = openTicket();
    var now = OPENED_AT.plus(afterOpening);

    var marked = ticket.markOutOfSla(now);

    assertThat(marked).isEqualTo(expectedMarked);
    assertThat(ticket.isOutOfSla()).isEqualTo(expectedMarked);
    assertThat(ticket.getOutOfSlaAt()).isEqualTo(expectedMarked ? now : null);
  }

  @Requirement("RIA-95")
  @Test
  void shouldKeepFirstMarkTime() {
    var ticket = openTicket();
    var first = OPENED_AT.plus(Duration.ofHours(24));
    ticket.markOutOfSla(first);

    var markedAgain = ticket.markOutOfSla(OPENED_AT.plus(Duration.ofHours(25)));

    assertThat(markedAgain).isFalse();
    assertThat(ticket.getOutOfSlaAt()).isEqualTo(first);
  }

  @Requirement("RIA-95")
  @Test
  void shouldNeverMarkTicketClosedInTime() {
    var ticket = ticketAssignedToBruno();
    ticket.close(BRUNO, OPENED_AT.plus(Duration.ofHours(23).plusMinutes(59)), null);

    var marked = ticket.markOutOfSla(OPENED_AT.plus(Duration.ofHours(25)));

    assertThat(marked).isFalse();
    assertThat(ticket.isOutOfSla()).isFalse();
    assertThat(ticket.getOutOfSlaAt()).isNull();
  }

  @Requirement("RIA-95")
  @ParameterizedTest(name = "closed {0} after opening")
  @CsvSource({"PT24H", "PT30H"})
  void shouldMarkTicketClosedAtOrAfterItsDeadline(Duration afterOpening) {
    var ticket = ticketAssignedToBruno();
    var closedAt = OPENED_AT.plus(afterOpening);

    ticket.close(BRUNO, closedAt, null);

    assertThat(ticket.isOutOfSla()).isTrue();
    assertThat(ticket.getOutOfSlaAt()).isEqualTo(closedAt).isEqualTo(ticket.getResolvedAt());
  }

  @Requirement("RIA-95")
  @Test
  void shouldKeepMarkWhenOverdueTicketIsClosed() {
    var ticket = ticketAssignedToBruno();
    var markedAt = OPENED_AT.plus(Duration.ofHours(24).plusMinutes(1));
    ticket.markOutOfSla(markedAt);

    ticket.close(BRUNO, OPENED_AT.plus(Duration.ofHours(26)), null);

    assertThat(ticket.getOutOfSlaAt()).isEqualTo(markedAt);
  }

  @Requirement("RIA-95")
  @Test
  void shouldRejectMarkWithoutTime() {
    var ticket = openTicket();

    assertThatThrownBy(() -> ticket.markOutOfSla(null))
        .isInstanceOf(IllegalArgumentException.class);
    assertThat(ticket.isOutOfSla()).isFalse();
  }
}
