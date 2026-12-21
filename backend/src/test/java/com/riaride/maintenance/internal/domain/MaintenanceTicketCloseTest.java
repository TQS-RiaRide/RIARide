package com.riaride.maintenance.internal.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.riaride.FixedClockConfiguration;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

// Unit test (Surefire): the technician assigned to an open ticket closes it after the repair
// (RIA-94). Closing records when the ticket was resolved, from which the KPIs compute the time to
// repair. Only the assigned technician can close it, and only once: a second close keeps the
// first resolution time. Being the assigned technician is checked first, so a technician who is
// not assigned is refused the same way whether the ticket is open or closed.
class MaintenanceTicketCloseTest {

  private static final Instant OPENED_AT = FixedClockConfiguration.NOW;
  private static final Instant ASSIGNED_AT = OPENED_AT.plus(Duration.ofMinutes(5));
  private static final Instant RESOLVED_AT = OPENED_AT.plus(Duration.ofHours(3));
  private static final Instant LATER = RESOLVED_AT.plus(Duration.ofHours(1));
  private static final UUID VEHICLE = UUID.fromString("00000000-0000-0000-0000-0000000e0901");

  // Keycloak user ids of the RodaLeve technicians Bruno Costa and Carla Dias.
  private static final String BRUNO = "3f2b8c1e-5d4a-4e6f-9a7b-1c2d3e4f5a6b";
  private static final String CARLA = "8a9b0c1d-2e3f-4a5b-8c6d-7e8f9a0b1c2d";

  private static final UUID TRIP = UUID.fromString("00000000-0000-0000-0000-0000000f0001");
  private static final UUID PASS = UUID.fromString("00000000-0000-0000-0000-0000000b0001");

  private static MaintenanceTicket openTicket() {
    return MaintenanceTicket.openByOperator(
        VEHICLE, "Chain keeps slipping", OPENED_AT, Duration.ofHours(24));
  }

  private static MaintenanceTicket ticketAssignedToBruno() {
    var ticket = openTicket();
    ticket.assignTo(BRUNO, ASSIGNED_AT);
    return ticket;
  }

  @Requirement("RIA-94")
  @Test
  void shouldOpenATicketThatIsNotResolved() {
    assertThat(openTicket().getResolvedAt()).isNull();
  }

  @Requirement("RIA-94")
  @Test
  void shouldCloseTheTicketAndRecordWhenItWasResolvedWhenTheAssignedTechnicianClosesIt() {
    var ticket = ticketAssignedToBruno();

    ticket.close(BRUNO, RESOLVED_AT, null);

    assertThat(ticket.getStatus()).isEqualTo(TicketStatus.CLOSED);
    assertThat(ticket.getResolvedAt()).isEqualTo(RESOLVED_AT);
    assertThat(Duration.between(ticket.getOpenedAt(), ticket.getResolvedAt()))
        .isEqualTo(Duration.ofHours(3));
    assertThat(ticket.getTechnicianId()).isEqualTo(BRUNO);
    assertThat(ticket.getAssignedAt()).isEqualTo(ASSIGNED_AT);
  }

  @Requirement("RIA-94")
  @Test
  void shouldRefuseToCloseWhenTheTechnicianIsNotTheAssignedOne() {
    var ticket = ticketAssignedToBruno();

    assertThatThrownBy(() -> ticket.close(CARLA, RESOLVED_AT, null))
        .isInstanceOf(NotAssignedTechnicianException.class);
    assertThat(ticket.getStatus()).isEqualTo(TicketStatus.OPEN);
    assertThat(ticket.getResolvedAt()).isNull();
  }

  @Requirement("RIA-94")
  @Test
  void shouldRefuseToCloseATicketAssignedToNobody() {
    var ticket = openTicket();

    assertThatThrownBy(() -> ticket.close(BRUNO, RESOLVED_AT, null))
        .isInstanceOf(NotAssignedTechnicianException.class);
    assertThat(ticket.getStatus()).isEqualTo(TicketStatus.OPEN);
    assertThat(ticket.getResolvedAt()).isNull();
  }

  // The first close keeps its resolution time, which the time-to-repair KPI uses.
  @Requirement("RIA-94")
  @Test
  void shouldRefuseASecondCloseAndKeepTheFirstResolutionTime() {
    var ticket = ticketAssignedToBruno();
    ticket.close(BRUNO, RESOLVED_AT, null);

    assertThatThrownBy(() -> ticket.close(BRUNO, LATER, null))
        .isInstanceOf(TicketNotOpenException.class);
    assertThat(ticket.getStatus()).isEqualTo(TicketStatus.CLOSED);
    assertThat(ticket.getResolvedAt()).isEqualTo(RESOLVED_AT);
    assertThat(Duration.between(ticket.getOpenedAt(), ticket.getResolvedAt()))
        .isEqualTo(Duration.ofHours(3));
  }

  @Requirement("RIA-94")
  @Test
  void shouldRefuseAnotherTechnicianAsNotAssignedEvenWhenTheTicketIsClosed() {
    var ticket = ticketAssignedToBruno();
    ticket.close(BRUNO, RESOLVED_AT, null);

    assertThatThrownBy(() -> ticket.close(CARLA, LATER, null))
        .isInstanceOf(NotAssignedTechnicianException.class);
    assertThat(ticket.getResolvedAt()).isEqualTo(RESOLVED_AT);
  }

  @Requirement("RIA-94")
  @Test
  void shouldRefuseToAssignAClosedTicket() {
    var ticket = ticketAssignedToBruno();
    ticket.close(BRUNO, RESOLVED_AT, null);

    assertThatThrownBy(() -> ticket.assignTo(CARLA, LATER))
        .isInstanceOf(TicketNotOpenException.class);
    assertThat(ticket.getTechnicianId()).isEqualTo(BRUNO);
    assertThat(ticket.getAssignedAt()).isEqualTo(ASSIGNED_AT);
  }

  @Requirement("RIA-94")
  @Test
  void shouldRefuseToCloseWithoutATechnicianOrATime() {
    var ticket = ticketAssignedToBruno();

    assertThatThrownBy(() -> ticket.close(null, RESOLVED_AT, null))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> ticket.close(BRUNO, null, null))
        .isInstanceOf(IllegalArgumentException.class);
    assertThat(ticket.getStatus()).isEqualTo(TicketStatus.OPEN);
    assertThat(ticket.getResolvedAt()).isNull();
  }

  // RIA-1145: the optional resolution note.
  @Requirement("RIA-1145")
  @Test
  void shouldKeepTheResolutionNoteWithoutSurroundingSpaces() {
    var ticket = ticketAssignedToBruno();

    ticket.close(BRUNO, RESOLVED_AT, "  Replaced the chain.\n ");

    assertThat(ticket.getResolutionNote()).isEqualTo("Replaced the chain.");
  }

  @Requirement("RIA-1145")
  @ParameterizedTest
  @NullSource
  @ValueSource(strings = {"", "   ", "\n\t"})
  void shouldCloseWithoutANoteWhenNoneIsWritten(String note) {
    var ticket = ticketAssignedToBruno();

    ticket.close(BRUNO, RESOLVED_AT, note);

    assertThat(ticket.getStatus()).isEqualTo(TicketStatus.CLOSED);
    assertThat(ticket.getResolutionNote()).isNull();
  }

  @Requirement("RIA-1145")
  @ParameterizedTest
  @ValueSource(ints = {1, 499, 500})
  void shouldAcceptANoteOfUpTo500Characters(int length) {
    var ticket = ticketAssignedToBruno();

    ticket.close(BRUNO, RESOLVED_AT, "x".repeat(length));

    assertThat(ticket.getResolutionNote()).hasSize(length);
  }

  // PostgreSQL text cannot hold the NUL character.
  @Requirement("RIA-1145")
  @ParameterizedTest
  @MethodSource("invalidNotes")
  void shouldRefuseAnInvalidNoteAndLeaveTheTicketOpen(String note) {
    var ticket = ticketAssignedToBruno();

    assertThatThrownBy(() -> ticket.close(BRUNO, RESOLVED_AT, note))
        .isInstanceOfSatisfying(
            InvalidTicketException.class,
            refused -> assertThat(refused.getField()).isEqualTo("resolutionNote"));
    assertThat(ticket.getStatus()).isEqualTo(TicketStatus.OPEN);
    assertThat(ticket.getResolvedAt()).isNull();
    assertThat(ticket.getResolutionNote()).isNull();
  }

  static Stream<String> invalidNotes() {
    return Stream.of("x".repeat(501), "Replaced\u0000the chain");
  }

  // RIA-114: a ticket for a bike a guest has just used is linked to that trip and pass, and the
  // technician may attribute the damage to the guest when closing it.

  @Requirement("RIA-114")
  @Test
  void shouldLinkAnOpenTicketToATripAndItsPass() {
    var ticket = openTicket();

    var linked = ticket.linkToTrip(TRIP, PASS);

    assertThat(linked).isTrue();
    assertThat(ticket.getTripId()).isEqualTo(TRIP);
    assertThat(ticket.getPassId()).isEqualTo(PASS);
  }

  @Requirement("RIA-114")
  @Test
  void shouldKeepTheFirstLinkWhenLinkedAgain() {
    var ticket = openTicket();
    ticket.linkToTrip(TRIP, PASS);

    var linked = ticket.linkToTrip(UUID.randomUUID(), UUID.randomUUID());

    assertThat(linked).isFalse();
    assertThat(ticket.getTripId()).isEqualTo(TRIP);
    assertThat(ticket.getPassId()).isEqualTo(PASS);
  }

  @Requirement("RIA-114")
  @Test
  void shouldNotLinkAClosedTicket() {
    var ticket = ticketAssignedToBruno();
    ticket.close(BRUNO, RESOLVED_AT, null);

    assertThat(ticket.linkToTrip(TRIP, PASS)).isFalse();
    assertThat(ticket.getPassId()).isNull();
  }

  @Requirement("RIA-114")
  @Test
  void shouldRefuseALinkWithoutATripOrAPass() {
    var ticket = openTicket();

    assertThatThrownBy(() -> ticket.linkToTrip(null, PASS))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> ticket.linkToTrip(TRIP, null))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Requirement("RIA-114")
  @Test
  void shouldRecordDamageAttributedToTheGuestWhenTheTicketIsLinkedToAPass() {
    var ticket = ticketAssignedToBruno();
    ticket.linkToTrip(TRIP, PASS);

    ticket.close(BRUNO, RESOLVED_AT, null, true);

    assertThat(ticket.getStatus()).isEqualTo(TicketStatus.CLOSED);
    assertThat(ticket.isDamageAttributed()).isTrue();
  }

  @Requirement("RIA-114")
  @Test
  void shouldAttributeNoDamageByDefault() {
    var ticket = ticketAssignedToBruno();
    ticket.linkToTrip(TRIP, PASS);

    ticket.close(BRUNO, RESOLVED_AT, null);

    assertThat(ticket.isDamageAttributed()).isFalse();
  }

  @Requirement("RIA-114")
  @Test
  void shouldRefuseDamageOnATicketLinkedToNoPassAndLeaveItOpen() {
    var ticket = ticketAssignedToBruno();

    assertThatThrownBy(() -> ticket.close(BRUNO, RESOLVED_AT, null, true))
        .isInstanceOfSatisfying(
            InvalidTicketException.class,
            refused -> assertThat(refused.getField()).isEqualTo("damageAttributedToGuest"));
    assertThat(ticket.getStatus()).isEqualTo(TicketStatus.OPEN);
    assertThat(ticket.isDamageAttributed()).isFalse();
  }
}
