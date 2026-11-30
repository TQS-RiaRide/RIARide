package com.riaride.maintenance.internal.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.Mockito.mockingDetails;
import static org.mockito.Mockito.when;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.riaride.FixedClockConfiguration;
import com.riaride.RowLocks;
import com.riaride.TestcontainersConfiguration;
import com.riaride.accounts.TechnicianDirectory;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

// Integration test (Failsafe): assigning a ticket (RIA-93) with PostgreSQL in Testcontainers.
// The technician check is an HTTP call to Keycloak, so it runs with no transaction open and the
// ticket row not locked; the assignment then locks the row (SELECT ... FOR UPDATE), so two
// assignments of one ticket at the same time are serialized and the last one wins. The waiting
// transaction is detected in pg_locks, so there is no fixed sleep.
@SpringBootTest
@Import({TestcontainersConfiguration.class, FixedClockConfiguration.class})
class AssignTechnicianLockingIT {

  private static final UUID HUB = UUID.fromString("00000000-0000-0000-0000-00000000a393");
  private static final String LOCK_TICKET =
      "select id from maintenance_ticket where id = ? for update nowait";

  // Keycloak user ids of the RodaLeve technicians Bruno Costa and Carla Dias.
  private static final String BRUNO = "3f2b8c1e-5d4a-4e6f-9a7b-1c2d3e4f5a6b";
  private static final String CARLA = "8a9b0c1d-2e3f-4a5b-8c6d-7e8f9a0b1c2d";

  @Autowired private AssignTechnicianService assignTechnician;

  @Autowired private TransactionTemplate transactions;

  @Autowired private JdbcTemplate jdbc;

  @Autowired private DataSource dataSource;

  @MockitoBean private TechnicianDirectory technicians;

  private UUID ticketId;

  @BeforeEach
  void openTicket() {
    cleanUp();
    jdbc.update(
        """
        insert into hub (id, name, kind, hotel_id, latitude, longitude, capacity)
        values (?, 'Praia – RIA-93 locking test hub', 'TOURIST_SPOT', null, 40.64, -8.75, 5)
        """,
        HUB);
    var vehicleId = UUID.randomUUID();
    jdbc.update(
        """
        insert into vehicle (id, code, type, status, hub_id, battery_pct)
        values (?, 'RIA93L-1', 'E_BIKE', 'MAINTENANCE', ?, 80)
        """,
        vehicleId,
        HUB);
    ticketId = UUID.randomUUID();
    var openedAt = Instant.parse("2026-11-30T08:00:00Z");
    jdbc.update(
        """
        insert into maintenance_ticket (id, vehicle_id, source, status, description, opened_at,
                                        sla_due_at)
        values (?, ?, 'OPERATOR', 'OPEN', 'Saddle is broken', ?, ?)
        """,
        ticketId,
        vehicleId,
        Timestamp.from(openedAt),
        Timestamp.from(openedAt.plus(Duration.ofHours(24))));
  }

  @AfterEach
  void cleanUp() {
    jdbc.update(
        """
        delete from maintenance_ticket
        where vehicle_id in (select id from vehicle where code like 'RIA93L-%')
        """);
    jdbc.update("delete from vehicle where code like 'RIA93L-%'");
    jdbc.update("delete from hub where id = ?", HUB);
  }

  @Requirement("RIA-93")
  @Test
  void shouldCheckTheTechnicianWithNoTransactionOpenAndTheTicketNotLocked() {
    var inTransaction = new AtomicBoolean(true);
    var ticketLocked = new AtomicBoolean(true);
    when(technicians.isTechnician(BRUNO))
        .thenAnswer(call -> {
          inTransaction.set(TransactionSynchronizationManager.isActualTransactionActive());
          ticketLocked.set(RowLocks.isLocked(dataSource, LOCK_TICKET, ticketId));
          return true;
        });

    assignTechnician.assign(ticketId, BRUNO);

    assertThat(inTransaction).isFalse();
    assertThat(ticketLocked).isFalse();
    assertThat(storedTechnician()).isEqualTo(BRUNO);
  }

  // Another transaction holds the ticket (a concurrent assignment). The new assignment has
  // already checked its technician with Keycloak when it waits for the row, and is applied after
  // the other one commits: the last assignment wins.
  @Requirement("RIA-93")
  @Test
  void shouldWaitForAConcurrentAssignmentAndWinAfterIt() throws Exception {
    when(technicians.isTechnician(BRUNO)).thenReturn(true);
    var held = new CountDownLatch(1);
    var assigned = new CountDownLatch(1);
    var checksBeforeWaiting = new AtomicInteger(-1);

    var other =
        CompletableFuture.runAsync(() ->
            transactions.executeWithoutResult(status -> {
              jdbc.queryForObject(
                  "select id from maintenance_ticket where id = ? for update",
                  UUID.class,
                  ticketId);
              held.countDown();
              await()
                  .atMost(Duration.ofSeconds(5))
                  .until(() -> assigned.getCount() == 0 || aTransactionWaitsForALock());
              checksBeforeWaiting.set(mockingDetails(technicians).getInvocations().size());
              jdbc.update(
                  """
                  update maintenance_ticket set technician_id = ?, assigned_at = ? where id = ?
                  """,
                  CARLA,
                  Timestamp.from(Instant.parse("2026-11-30T09:00:00Z")),
                  ticketId);
            }));
    var assignment =
        CompletableFuture.runAsync(() -> {
          awaitLatch(held);
          try {
            assignTechnician.assign(ticketId, BRUNO);
          } finally {
            assigned.countDown();
          }
        });
    CompletableFuture.allOf(other, assignment).get(10, TimeUnit.SECONDS);

    assertThat(checksBeforeWaiting).as("technician checked before waiting for the row").hasValue(1);
    assertThat(storedTechnician()).isEqualTo(BRUNO);
    assertThat(
            jdbc.queryForObject(
                "select assigned_at from maintenance_ticket where id = ?",
                Timestamp.class,
                ticketId))
        .isEqualTo(Timestamp.from(FixedClockConfiguration.NOW));
  }

  private String storedTechnician() {
    return jdbc.queryForObject(
        "select technician_id from maintenance_ticket where id = ?", String.class, ticketId);
  }

  private boolean aTransactionWaitsForALock() {
    return Boolean.TRUE.equals(
        jdbc.queryForObject(
            "select exists (select 1 from pg_locks where not granted)", Boolean.class));
  }

  private static void awaitLatch(CountDownLatch latch) {
    try {
      latch.await(5, TimeUnit.SECONDS);
    } catch (InterruptedException interrupted) {
      Thread.currentThread().interrupt();
      throw new IllegalStateException(interrupted);
    }
  }
}
