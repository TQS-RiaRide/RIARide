package com.riaride.maintenance.internal.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.riaride.FixedClockConfiguration;
import com.riaride.accounts.TechnicianDirectory;
import com.riaride.accounts.TechnicianDirectoryUnavailableException;
import com.riaride.maintenance.internal.domain.InvalidTicketException;
import com.riaride.maintenance.internal.domain.MaintenanceTicket;
import com.riaride.maintenance.internal.domain.TicketStatus;
import com.riaride.maintenance.internal.persistence.MaintenanceTicketRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionOperations;

// Unit test (Surefire): an operator or admin gives an open ticket to a technician (RIA-93). The
// checks run in the order of the spec, so each error has one answer: the technician id's format
// (400), the ticket's existence without a lock (404), the technician with the identity provider
// (422, 503), then, under the ticket's row lock, the assignment. The identity provider is an HTTP
// call, so it runs outside the transaction, before the ticket row is locked. The accounts module's
// TechnicianDirectory and the repository are the mocked boundaries; the transaction is a
// recording fake that tells whether a call happens inside it.
@ExtendWith(MockitoExtension.class)
class AssignTechnicianServiceTest {

  private static final Instant OPENED_AT = Instant.parse("2026-11-30T08:00:00Z");
  private static final Instant NOW = FixedClockConfiguration.NOW;
  private static final UUID TICKET = UUID.fromString("00000000-0000-0000-0000-0000000a0931");
  private static final UUID VEHICLE = UUID.fromString("00000000-0000-0000-0000-0000000e0501");

  // Keycloak user ids of the RodaLeve technicians Bruno Costa and Carla Dias.
  private static final String BRUNO = "3f2b8c1e-5d4a-4e6f-9a7b-1c2d3e4f5a6b";
  private static final String CARLA = "8a9b0c1d-2e3f-4a5b-8c6d-7e8f9a0b1c2d";

  @Mock private MaintenanceTicketRepository tickets;

  @Mock private TechnicianDirectory technicians;

  private RecordingTransactions transactions;
  private AssignTechnicianService service;

  @BeforeEach
  void setUp() {
    transactions = new RecordingTransactions();
    service = serviceAt(Clock.fixed(NOW, ZoneOffset.UTC));
  }

  private AssignTechnicianService serviceAt(Clock clock) {
    return new AssignTechnicianService(tickets, technicians, transactions, clock);
  }

  private static MaintenanceTicket openTicket() {
    return MaintenanceTicket.openByOperator(
        VEHICLE, "Rear brake does not work", OPENED_AT, Duration.ofHours(24));
  }

  private MaintenanceTicket givenAnOpenTicketAndATechnician(String technicianId) {
    var ticket = openTicket();
    when(tickets.existsById(TICKET)).thenReturn(true);
    when(technicians.isTechnician(technicianId)).thenReturn(true);
    when(tickets.findByIdForUpdate(TICKET)).thenReturn(Optional.of(ticket));
    return ticket;
  }

  @Requirement("RIA-93")
  @Test
  void shouldAssignAnOpenTicketToATechnicianAtTheTimeOfTheClock() {
    givenAnOpenTicketAndATechnician(BRUNO);

    var assigned = service.assign(TICKET, BRUNO);

    assertThat(assigned.getTechnicianId()).isEqualTo(BRUNO);
    assertThat(assigned.getAssignedAt()).isEqualTo(NOW);
    assertThat(assigned.getStatus()).isEqualTo(TicketStatus.OPEN);
    assertThat(transactions.executed).isOne();
  }

  // timestamptz keeps microseconds: the answer shows the time as it is stored (as RIA-92 does).
  @Requirement("RIA-93")
  @Test
  void shouldKeepTheTimeOfTheAssignmentToTheMicrosecond() {
    givenAnOpenTicketAndATechnician(BRUNO);
    var service = serviceAt(Clock.fixed(NOW.plusNanos(123_456_789), ZoneOffset.UTC));

    var assigned = service.assign(TICKET, BRUNO);

    assertThat(assigned.getAssignedAt()).isEqualTo(NOW.plusNanos(123_456_000));
  }

  @Requirement("RIA-93")
  @Test
  void shouldReplaceThePreviousTechnicianWithTheTimeOfTheNewAssignment() {
    var ticket = givenAnOpenTicketAndATechnician(CARLA);
    ticket.assignTo(BRUNO, OPENED_AT.plus(Duration.ofMinutes(10)));

    var assigned = service.assign(TICKET, CARLA);

    assertThat(assigned.getTechnicianId()).isEqualTo(CARLA);
    assertThat(assigned.getAssignedAt()).isEqualTo(NOW);
  }

  @Requirement("RIA-93")
  @Test
  void shouldKeepTheTimeOfTheAssignmentWhenTheSameTechnicianIsAssignedAgain() {
    var firstAssignment = OPENED_AT.plus(Duration.ofMinutes(10));
    var ticket = givenAnOpenTicketAndATechnician(BRUNO);
    ticket.assignTo(BRUNO, firstAssignment);

    var assigned = service.assign(TICKET, BRUNO);

    assertThat(assigned.getTechnicianId()).isEqualTo(BRUNO);
    assertThat(assigned.getAssignedAt()).isEqualTo(firstAssignment);
  }

  // The order of the spec: the ticket's existence (no lock), the technician (an HTTP call, outside
  // the transaction), then the ticket's row lock, inside the transaction.
  @Requirement("RIA-93")
  @Test
  void shouldCheckTheTechnicianOutsideTheTransactionBeforeLockingTheTicket() {
    var ticket = openTicket();
    when(tickets.existsById(TICKET)).thenReturn(true);
    when(technicians.isTechnician(BRUNO))
        .thenAnswer(call -> {
          assertThat(transactions.active).as("checked inside a transaction").isFalse();
          return true;
        });
    when(tickets.findByIdForUpdate(TICKET))
        .thenAnswer(call -> {
          assertThat(transactions.active).as("ticket locked inside the transaction").isTrue();
          return Optional.of(ticket);
        });

    service.assign(TICKET, BRUNO);

    var order = inOrder(tickets, technicians);
    order.verify(tickets).existsById(TICKET);
    order.verify(technicians).isTechnician(BRUNO);
    order.verify(tickets).findByIdForUpdate(TICKET);
  }

  // A 404 before the technician check, so an unknown ticket never reaches Keycloak.
  @Requirement("RIA-93")
  @Test
  void shouldReportAnUnknownTicketWithoutCallingTheIdentityProvider() {
    when(tickets.existsById(TICKET)).thenReturn(false);

    assertThatThrownBy(() -> service.assign(TICKET, BRUNO))
        .isInstanceOf(TicketNotFoundException.class);

    verifyNoInteractions(technicians);
    verify(tickets, never()).findByIdForUpdate(any());
    assertThat(transactions.executed).isZero();
  }

  @Requirement("RIA-93")
  @Test
  void shouldRefuseAUserWhoIsNotATechnicianAndLeaveTheTicketUnchanged() {
    when(tickets.existsById(TICKET)).thenReturn(true);
    when(technicians.isTechnician(CARLA)).thenReturn(false);

    assertThatThrownBy(() -> service.assign(TICKET, CARLA))
        .isInstanceOf(NotATechnicianException.class);

    verify(tickets, never()).findByIdForUpdate(any());
    verify(tickets, never()).save(any());
    assertThat(transactions.executed).isZero();
  }

  @Requirement("RIA-93")
  @Test
  void shouldReportTheIdentityProviderUnavailableAndLeaveTheTicketUnchanged() {
    var outage = new TechnicianDirectoryUnavailableException("Keycloak is down", null);
    when(tickets.existsById(TICKET)).thenReturn(true);
    when(technicians.isTechnician(BRUNO)).thenThrow(outage);

    assertThatThrownBy(() -> service.assign(TICKET, BRUNO)).isSameAs(outage);

    verify(tickets, never()).findByIdForUpdate(any());
    verify(tickets, never()).save(any());
    assertThat(transactions.executed).isZero();
  }

  // The format is checked first: the id goes into the identity provider's request path.
  @Requirement("RIA-93")
  @ParameterizedTest
  @NullAndEmptySource
  @ValueSource(
      strings = {
        "3F2B8C1E-5D4A-4E6F-9A7B-1C2D3E4F5A6B",
        "3f2b8c1e-5d4a-4e6f-9a7b-1c2d3e4f5a6",
        "3f2b8c1e-5d4a-4e6f-9a7b-1c2d3e4f5a6b0",
        "bruno.costa"
      })
  void shouldRefuseAMalformedTechnicianIdBeforeLookingAnythingUp(String technicianId) {
    assertThatThrownBy(() -> service.assign(TICKET, technicianId))
        .isInstanceOfSatisfying(
            InvalidTicketException.class,
            invalid -> assertThat(invalid.getField()).isEqualTo("technicianId"));

    verifyNoInteractions(tickets, technicians);
    assertThat(transactions.executed).isZero();
  }

  // The ticket was there when checked, but not when locked: still a 404, nothing assigned.
  @Requirement("RIA-93")
  @Test
  void shouldReportAnUnknownTicketWhenItIsGoneOnceLocked() {
    when(tickets.existsById(TICKET)).thenReturn(true);
    when(technicians.isTechnician(BRUNO)).thenReturn(true);
    when(tickets.findByIdForUpdate(TICKET)).thenReturn(Optional.empty());

    assertThatThrownBy(() -> service.assign(TICKET, BRUNO))
        .isInstanceOf(TicketNotFoundException.class);

    verify(tickets, never()).save(any());
  }

  // Runs the callback as a transaction would, and records whether one is in progress.
  private static final class RecordingTransactions implements TransactionOperations {

    private boolean active;
    private int executed;

    @Override
    public <T> T execute(TransactionCallback<T> action) {
      executed++;
      active = true;
      try {
        return action.doInTransaction(new SimpleTransactionStatus());
      } finally {
        active = false;
      }
    }
  }
}
