package com.riaride.maintenance.internal.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.riaride.FixedClockConfiguration;
import java.time.Duration;
import java.util.UUID;
import org.junit.jupiter.api.Test;

// Unit test (Surefire): a guest who is riding a bike, or just returned it, reports a problem with
// it (RIA-133). The ticket is an ordinary one, from a different source, with the same 24-hour SLA.
class MaintenanceTicketGuestTest {

  private static final UUID VEHICLE = UUID.fromString("00000000-0000-0000-0000-0000000e0901");
  private static final Duration SLA = Duration.ofHours(24);

  @Requirement("RIA-3830")
  @Test
  void shouldOpenAnOpenTicketFromAGuestDueTheSlaAfterNow() {
    var now = FixedClockConfiguration.NOW;

    var ticket = MaintenanceTicket.openByGuest(VEHICLE, "  The brake squeals  ", now, SLA);

    assertThat(ticket.getSource()).isEqualTo(TicketSource.GUEST);
    assertThat(ticket.getStatus()).isEqualTo(TicketStatus.OPEN);
    assertThat(ticket.getDescription()).isEqualTo("The brake squeals");
    assertThat(ticket.getOpenedAt()).isEqualTo(now);
    assertThat(ticket.getSlaDueAt()).isEqualTo(now.plus(SLA));
  }

  @Requirement("RIA-3830")
  @Test
  void shouldRefuseAGuestTicketWithoutADescription() {
    assertThatThrownBy(
            () -> MaintenanceTicket.openByGuest(VEHICLE, "   ", FixedClockConfiguration.NOW, SLA))
        .isInstanceOf(InvalidTicketException.class);
  }
}
