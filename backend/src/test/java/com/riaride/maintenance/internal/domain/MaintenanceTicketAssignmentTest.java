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
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

// Unit test (Surefire): an open maintenance ticket is given to a technician, identified by their
// Keycloak user id, and can be given to another one (RIA-93). The ticket stays OPEN; it records
// the technician and the time of the assignment, which a repeated assignment to the same
// technician keeps, so the time to repair is not reset. A ticket that is no longer open cannot be
// assigned: that rule's test is in MaintenanceTicketCloseTest (RIA-94).
class MaintenanceTicketAssignmentTest {

  private static final Instant OPENED_AT = FixedClockConfiguration.NOW;
  private static final Instant FIRST_ASSIGNMENT = OPENED_AT.plus(Duration.ofMinutes(5));
  private static final Instant SECOND_ASSIGNMENT = OPENED_AT.plus(Duration.ofHours(2));
  private static final UUID VEHICLE = UUID.fromString("00000000-0000-0000-0000-0000000e0501");

  // Keycloak user ids of the RodaLeve technicians Bruno Costa and Carla Dias.
  private static final String BRUNO = "3f2b8c1e-5d4a-4e6f-9a7b-1c2d3e4f5a6b";
  private static final String CARLA = "8a9b0c1d-2e3f-4a5b-8c6d-7e8f9a0b1c2d";

  private static MaintenanceTicket openTicket() {
    return MaintenanceTicket.openByOperator(
        VEHICLE, "Rear brake does not work", OPENED_AT, Duration.ofHours(24));
  }

  @Requirement("RIA-93")
  @Test
  void shouldOpenATicketThatIsAssignedToNobody() {
    var ticket = openTicket();

    assertThat(ticket.getTechnicianId()).isNull();
    assertThat(ticket.getAssignedAt()).isNull();
  }

  @Requirement("RIA-93")
  @Test
  void shouldAssignAnOpenTicketToATechnicianAndKeepItOpen() {
    var ticket = openTicket();

    ticket.assignTo(BRUNO, FIRST_ASSIGNMENT);

    assertThat(ticket.getTechnicianId()).isEqualTo(BRUNO);
    assertThat(ticket.getAssignedAt()).isEqualTo(FIRST_ASSIGNMENT);
    assertThat(ticket.getStatus()).isEqualTo(TicketStatus.OPEN);
  }

  @Requirement("RIA-93")
  @Test
  void shouldReplaceThePreviousTechnicianWithTheTimeOfTheNewAssignment() {
    var ticket = openTicket();
    ticket.assignTo(BRUNO, FIRST_ASSIGNMENT);

    ticket.assignTo(CARLA, SECOND_ASSIGNMENT);

    assertThat(ticket.getTechnicianId()).isEqualTo(CARLA);
    assertThat(ticket.getAssignedAt()).isEqualTo(SECOND_ASSIGNMENT);
    assertThat(ticket.getStatus()).isEqualTo(TicketStatus.OPEN);
  }

  // Product Owner, 29 November 2026: the time to repair is not reset.
  @Requirement("RIA-93")
  @Test
  void shouldKeepTheTimeOfTheAssignmentWhenAssignedToTheSameTechnicianAgain() {
    var ticket = openTicket();
    ticket.assignTo(BRUNO, FIRST_ASSIGNMENT);

    ticket.assignTo(BRUNO, SECOND_ASSIGNMENT);

    assertThat(ticket.getTechnicianId()).isEqualTo(BRUNO);
    assertThat(ticket.getAssignedAt()).isEqualTo(FIRST_ASSIGNMENT);
  }

  // Back to a technician the ticket had before is a new assignment, with a new time.
  @Requirement("RIA-93")
  @Test
  void shouldGiveANewTimeWhenReassignedBackToAPreviousTechnician() {
    var ticket = openTicket();
    ticket.assignTo(BRUNO, FIRST_ASSIGNMENT);
    ticket.assignTo(CARLA, FIRST_ASSIGNMENT.plus(Duration.ofMinutes(30)));

    ticket.assignTo(BRUNO, SECOND_ASSIGNMENT);

    assertThat(ticket.getTechnicianId()).isEqualTo(BRUNO);
    assertThat(ticket.getAssignedAt()).isEqualTo(SECOND_ASSIGNMENT);
  }

  @Requirement("RIA-93")
  @Test
  void shouldRefuseAnAssignmentWithoutATechnicianOrATime() {
    var ticket = openTicket();

    assertThatThrownBy(() -> ticket.assignTo(null, FIRST_ASSIGNMENT))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> ticket.assignTo(BRUNO, null))
        .isInstanceOf(IllegalArgumentException.class);
    assertThat(ticket.getTechnicianId()).isNull();
    assertThat(ticket.getAssignedAt()).isNull();
  }

  // A Keycloak user id: a canonical lowercase UUID, 36 characters with hyphens.
  @Requirement("RIA-93")
  @ParameterizedTest
  @ValueSource(
      strings = {
        BRUNO,
        CARLA,
        "00000000-0000-0000-0000-000000000000",
        "ffffffff-ffff-ffff-ffff-ffffffffffff"
      })
  void shouldAcceptACanonicalLowercaseUuidAsTechnicianId(String technicianId) {
    assertThat(MaintenanceTicket.validTechnicianId(technicianId)).isEqualTo(technicianId);
  }

  // Boundaries of the format: uppercase, 35 and 37 characters, no hyphens, a hyphen out of
  // place, a character that is not hexadecimal, spaces around it, and names instead of ids.
  @Requirement("RIA-93")
  @ParameterizedTest
  @NullAndEmptySource
  @ValueSource(
      strings = {
        "   ",
        "3F2B8C1E-5D4A-4E6F-9A7B-1C2D3E4F5A6B",
        "3f2b8c1e-5d4a-4e6f-9a7b-1C2d3e4f5a6b",
        "3f2b8c1e-5d4a-4e6f-9a7b-1c2d3e4f5a6",
        "3f2b8c1e-5d4a-4e6f-9a7b-1c2d3e4f5a6b0",
        "3f2b8c1e5d4a4e6f9a7b1c2d3e4f5a6b",
        "3f2b8c1e5-d4a-4e6f-9a7b-1c2d3e4f5a6b",
        "3f2b8c1e-5d4a-4e6f-9a7b-1c2d3e4f5a6g",
        " 3f2b8c1e-5d4a-4e6f-9a7b-1c2d3e4f5a6b",
        "3f2b8c1e-5d4a-4e6f-9a7b-1c2d3e4f5a6b ",
        "{3f2b8c1e-5d4a-4e6f-9a7b-1c2d3e4f5a6b}",
        "bruno.costa",
        "../../users/3f2b8c1e"
      })
  void shouldRefuseATechnicianIdThatIsNotACanonicalLowercaseUuid(String technicianId) {
    assertThatThrownBy(() -> MaintenanceTicket.validTechnicianId(technicianId))
        .isInstanceOfSatisfying(
            InvalidTicketException.class,
            invalid -> {
              assertThat(invalid.getField()).isEqualTo("technicianId");
              if (technicianId != null && !technicianId.isBlank()) {
                assertThat(invalid.getMessage()).doesNotContain(technicianId.strip());
              }
            });
  }
}
