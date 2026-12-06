package com.riaride.maintenance.internal.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.riaride.FixedClockConfiguration;
import com.riaride.TestcontainersConfiguration;
import com.riaride.maintenance.internal.domain.TicketNotOpenException;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

// Integration test (Failsafe): closing a ticket (RIA-94) with PostgreSQL in Testcontainers. The
// closed ticket and its bike's return to service are stored together, through the fleet module's
// API, which joins the transaction. A bike with another open ticket stays in maintenance. The
// ticket row is locked (SELECT ... FOR UPDATE), so a close that waits for a concurrent close finds
// the ticket closed and keeps the first resolution time. The waiting transaction is detected in
// pg_locks, so there is no fixed sleep.
@SpringBootTest
@Import({TestcontainersConfiguration.class, FixedClockConfiguration.class})
class CloseTicketLockingIT {

  private static final UUID HUB = UUID.fromString("00000000-0000-0000-0000-00000000a394");
  private static final Instant OPENED_AT = Instant.parse("2026-11-30T08:00:00Z");
  private static final Instant FIRST_RESOLVED_AT = Instant.parse("2026-11-30T09:30:00Z");

  // Keycloak user id of the RodaLeve technician Bruno Costa.
  private static final String BRUNO = "3f2b8c1e-5d4a-4e6f-9a7b-1c2d3e4f5a6b";

  @Autowired private CloseTicketService closeTicket;

  @Autowired private OpenTicketService openTicket;

  @Autowired private TransactionTemplate transactions;

  @Autowired private JdbcTemplate jdbc;

  private UUID vehicleId;
  private UUID ticketId;

  @BeforeEach
  void bikeInMaintenanceWithATicketAssignedToBruno() {
    cleanUp();
    jdbc.update(
        """
        insert into hub (id, name, kind, hotel_id, latitude, longitude, capacity)
        values (?, 'Praia – RIA-94 locking test hub', 'TOURIST_SPOT', null, 40.64, -8.75, 5)
        """,
        HUB);
    vehicleId = UUID.randomUUID();
    jdbc.update(
        """
        insert into vehicle (id, code, type, status, hub_id, battery_pct)
        values (?, 'RIA94L-1', 'E_BIKE', 'MAINTENANCE', ?, 80)
        """,
        vehicleId,
        HUB);
    ticketId = ticketAssignedToBruno();
  }

  @AfterEach
  void cleanUp() {
    jdbc.update(
        """
        delete from maintenance_ticket
        where vehicle_id in (select id from vehicle where code like 'RIA94L-%')
        """);
    jdbc.update("delete from vehicle where code like 'RIA94L-%'");
    jdbc.update("delete from hub where id = ?", HUB);
  }

  private UUID ticketAssignedToBruno() {
    var id = UUID.randomUUID();
    jdbc.update(
        """
        insert into maintenance_ticket (id, vehicle_id, source, status, description, opened_at,
                                        sla_due_at, technician_id, assigned_at)
        values (?, ?, 'OPERATOR', 'OPEN', 'Chain keeps slipping', ?, ?, ?, ?)
        """,
        id,
        vehicleId,
        Timestamp.from(OPENED_AT),
        Timestamp.from(OPENED_AT.plus(Duration.ofHours(24))),
        BRUNO,
        Timestamp.from(OPENED_AT.plus(Duration.ofMinutes(5))));
    return id;
  }

  @Requirement("RIA-94")
  @Test
  void shouldStoreTheClosedTicketAndTheBikeBackInServiceTogether() {
    closeTicket.close(ticketId, BRUNO);

    assertThat(
            jdbc.queryForMap(
                "select status, resolved_at from maintenance_ticket where id = ?", ticketId))
        .containsEntry("status", "CLOSED")
        .containsEntry("resolved_at", Timestamp.from(FixedClockConfiguration.NOW));
    assertThat(bikeStatus()).isEqualTo("AVAILABLE");
  }

  @Requirement("RIA-94")
  @Test
  void shouldKeepTheBikeInMaintenanceWhileAnotherOfItsTicketsIsOpen() {
    ticketAssignedToBruno();

    closeTicket.close(ticketId, BRUNO);

    assertThat(bikeStatus()).isEqualTo("MAINTENANCE");
  }

  // Another transaction holds the ticket and closes it (a concurrent close by the same
  // technician). The close that waited for the row finds it closed: 409, and the first resolution
  // time is kept.
  @Requirement("RIA-94")
  @Test
  void shouldRefuseACloseThatWaitedForAConcurrentCloseAndKeepTheFirstResolutionTime()
      throws Exception {
    var held = new CountDownLatch(1);
    var closed = new CountDownLatch(1);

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
                  .until(() -> closed.getCount() == 0 || aTransactionWaitsForALock());
              jdbc.update(
                  """
                  update maintenance_ticket set status = 'CLOSED', resolved_at = ? where id = ?
                  """,
                  Timestamp.from(FIRST_RESOLVED_AT),
                  ticketId);
            }));
    var close =
        CompletableFuture.runAsync(() -> {
          awaitLatch(held);
          try {
            closeTicket.close(ticketId, BRUNO);
          } finally {
            closed.countDown();
          }
        });

    assertThatThrownBy(() -> close.get(10, TimeUnit.SECONDS))
        .isInstanceOf(ExecutionException.class)
        .hasCauseInstanceOf(TicketNotOpenException.class);
    other.get(10, TimeUnit.SECONDS);
    assertThat(
            jdbc.queryForObject(
                "select resolved_at from maintenance_ticket where id = ?",
                Timestamp.class,
                ticketId))
        .isEqualTo(Timestamp.from(FIRST_RESOLVED_AT));
  }

  // Two technicians close the two open tickets of one bike at the same time. Each close must see
  // the other once it has committed, so the last one returns the bike to service: neither may
  // decide on a view where the other ticket is still open.
  @Requirement("RIA-94")
  @Test
  void shouldReturnTheBikeToServiceWhenItsLastTwoTicketsAreClosedAtTheSameTime() throws Exception {
    var otherTicket = ticketAssignedToBruno();

    runAlongsideAClose(() -> closeTicket.close(otherTicket, BRUNO));

    assertThat(statusOf(ticketId)).isEqualTo("CLOSED");
    assertThat(statusOf(otherTicket)).isEqualTo("CLOSED");
    assertThat(bikeStatus()).isEqualTo("AVAILABLE");
  }

  // An operator opens a new ticket for the bike while its last ticket is being closed. Whichever
  // commits first, the bike ends with an open ticket, so it must stay out of service.
  @Requirement("RIA-94")
  @Test
  void shouldKeepTheBikeInMaintenanceWhenATicketIsOpenedWhileItsLastOneIsClosed() throws Exception {
    runAlongsideAClose(() -> openTicket.open("RIA94L-1", "Bell is loose"));

    assertThat(statusOf(ticketId)).isEqualTo("CLOSED");
    assertThat(bikeStatus()).isEqualTo("MAINTENANCE");
  }

  // Runs the other change in a transaction that stays open until the close of ticketId has
  // finished or waits for a lock, then commits it: the close never sees a decision made on a row
  // that is about to change, whatever the order.
  private void runAlongsideAClose(Runnable other) throws Exception {
    var changed = new CountDownLatch(1);
    var closed = new CountDownLatch(1);
    var concurrent =
        CompletableFuture.runAsync(() ->
            transactions.executeWithoutResult(status -> {
              other.run();
              changed.countDown();
              await()
                  .atMost(Duration.ofSeconds(5))
                  .until(() -> closed.getCount() == 0 || aTransactionWaitsForALock());
            }));
    var close =
        CompletableFuture.runAsync(() -> {
          awaitLatch(changed);
          try {
            closeTicket.close(ticketId, BRUNO);
          } finally {
            closed.countDown();
          }
        });
    CompletableFuture.allOf(concurrent, close).get(10, TimeUnit.SECONDS);
  }

  private String statusOf(UUID ticket) {
    return jdbc.queryForObject(
        "select status from maintenance_ticket where id = ?", String.class, ticket);
  }

  private String bikeStatus() {
    return jdbc.queryForObject("select status from vehicle where id = ?", String.class, vehicleId);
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
