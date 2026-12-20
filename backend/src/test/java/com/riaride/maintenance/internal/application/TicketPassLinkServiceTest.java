package com.riaride.maintenance.internal.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.riaride.maintenance.internal.domain.MaintenanceTicket;
import com.riaride.maintenance.internal.domain.TicketStatus;
import com.riaride.maintenance.internal.persistence.MaintenanceTicketRepository;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

// Unit test (Surefire): the trips module links a ticket to the trip and pass of the guest who used
// the bike (RIA-114), and the deposit job asks whether an open ticket is still linked to a pass.
// The ticket is read with its row locked, so a link and a close never decide it at once.
@ExtendWith(MockitoExtension.class)
class TicketPassLinkServiceTest {

  private static final UUID TICKET = UUID.fromString("00000000-0000-0000-0000-0000000a0941");
  private static final UUID VEHICLE = UUID.fromString("00000000-0000-0000-0000-0000000e0901");
  private static final UUID TRIP = UUID.fromString("00000000-0000-0000-0000-0000000f0001");
  private static final UUID PASS = UUID.fromString("00000000-0000-0000-0000-0000000b0001");

  @Mock private MaintenanceTicketRepository tickets;

  private TicketPassLinkService service;

  @BeforeEach
  void setUp() {
    service = new TicketPassLinkService(tickets);
  }

  @Requirement("RIA-114")
  @Test
  void shouldLinkTheTicketToTheTripAndItsPass() {
    var ticket =
        MaintenanceTicket.openByOperator(
            VEHICLE, "Bent frame", Instant.parse("2026-12-02T20:00:00Z"), Duration.ofHours(24));
    when(tickets.findByIdForUpdate(TICKET)).thenReturn(Optional.of(ticket));

    assertThat(service.link(TICKET, TRIP, PASS)).isTrue();
    assertThat(ticket.getPassId()).isEqualTo(PASS);
  }

  @Requirement("RIA-114")
  @Test
  void shouldLinkNothingForAnUnknownTicket() {
    when(tickets.findByIdForUpdate(TICKET)).thenReturn(Optional.empty());

    assertThat(service.link(TICKET, TRIP, PASS)).isFalse();
  }

  @Requirement("RIA-114")
  @Test
  void shouldTellWhetherAnOpenTicketIsLinkedToThePass() {
    when(tickets.existsByPassIdAndStatus(PASS, TicketStatus.OPEN)).thenReturn(true);

    assertThat(service.hasOpenTicketLinkedTo(PASS)).isTrue();
    assertThat(service.hasOpenTicketLinkedTo(UUID.randomUUID())).isFalse();
  }
}
