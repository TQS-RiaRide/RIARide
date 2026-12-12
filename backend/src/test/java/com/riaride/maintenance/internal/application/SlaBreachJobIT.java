package com.riaride.maintenance.internal.application;

import static org.assertj.core.api.Assertions.assertThat;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.riaride.FixedClockConfiguration;
import com.riaride.TestcontainersConfiguration;
import com.riaride.maintenance.internal.persistence.MaintenanceTicketRepository;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CyclicBarrier;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionTemplate;

// Integration test (Failsafe): the job that checks the SLA deadlines (RIA-95) on PostgreSQL in
// Testcontainers. The mark is stored; two runs at once (two backend instances, or a slow run
// overlapping the next) mark a ticket once and keep the first time, since each ticket is marked
// under its row lock and checked again there. The context starts with the test interval, so the
// job never runs by itself during the tests.
@SpringBootTest
@Import({TestcontainersConfiguration.class, FixedClockConfiguration.class})
class SlaBreachJobIT {

  private static final UUID HUB = UUID.fromString("00000000-0000-0000-0000-00000000a395");
  private static final Instant OPENED_AT = Instant.parse("2026-11-29T08:00:00Z");
  private static final Instant DUE_AT = OPENED_AT.plus(Duration.ofHours(24));

  @Autowired private SlaBreachJob scheduledJob;

  @Autowired private MaintenanceTicketRepository tickets;

  @Autowired private TransactionTemplate transactions;

  @Autowired private JdbcTemplate jdbc;

  private UUID ticketId;

  @BeforeEach
  void bikeInMaintenanceWithAnOpenTicket() {
    cleanUp();
    jdbc.update(
        """
        insert into hub (id, name, kind, hotel_id, latitude, longitude, capacity)
        values (?, 'Salinas – RIA-95 job test hub', 'TOURIST_SPOT', null, 40.63, -8.66, 5)
        """,
        HUB);
    var vehicleId = UUID.randomUUID();
    jdbc.update(
        """
        insert into vehicle (id, code, type, status, hub_id, battery_pct)
        values (?, 'RIA95J-1', 'E_BIKE', 'MAINTENANCE', ?, 80)
        """,
        vehicleId,
        HUB);
    ticketId = UUID.randomUUID();
    jdbc.update(
        """
        insert into maintenance_ticket (id, vehicle_id, source, status, description, opened_at,
                                        sla_due_at)
        values (?, ?, 'OPERATOR', 'OPEN', 'Display does not turn on', ?, ?)
        """,
        ticketId,
        vehicleId,
        Timestamp.from(OPENED_AT),
        Timestamp.from(DUE_AT));
  }

  @AfterEach
  void cleanUp() {
    jdbc.update(
        """
        delete from maintenance_ticket
        where vehicle_id in (select id from vehicle where code like 'RIA95J-%')
        """);
    jdbc.update("delete from vehicle where code like 'RIA95J-%'");
    jdbc.update("delete from hub where id = ?", HUB);
  }

  // The application's job, on a clock this test sets: the context's clock is fixed elsewhere.
  private SlaBreachJob jobAt(Instant now) {
    return new SlaBreachJob(tickets, Clock.fixed(now, ZoneOffset.UTC), transactions);
  }

  private Timestamp storedMark() {
    return jdbc.queryForObject(
        "select out_of_sla_at from maintenance_ticket where id = ?", Timestamp.class, ticketId);
  }

  @Requirement("RIA-95")
  @Test
  void shouldStartWithTheJobScheduledButNotYetRun() {
    assertThat(scheduledJob).isNotNull();
    assertThat(storedMark()).isNull();
  }

  @Requirement("RIA-95")
  @Test
  void shouldStoreTheMarkOfATicketPastItsDeadline() {
    var now = DUE_AT.plus(Duration.ofMinutes(1));

    var marked = jobAt(now).markOverdue();

    assertThat(marked).isEqualTo(1);
    assertThat(storedMark()).isEqualTo(Timestamp.from(now));
  }

  @Requirement("RIA-95")
  @Test
  void shouldKeepTheFirstMarkOnTheNextRun() {
    var first = DUE_AT.plus(Duration.ofMinutes(1));
    jobAt(first).markOverdue();

    var markedAgain = jobAt(first.plus(Duration.ofMinutes(1))).markOverdue();

    assertThat(markedAgain).isZero();
    assertThat(storedMark()).isEqualTo(Timestamp.from(first));
  }

  @Requirement("RIA-95")
  @Test
  void shouldMarkATicketOnceWhenTwoRunsHappenAtOnce() throws Exception {
    var first = DUE_AT.plus(Duration.ofMinutes(1));
    var second = first.plusSeconds(1);
    var start = new CyclicBarrier(2);

    var one =
        CompletableFuture.supplyAsync(() -> {
          await(start);
          return jobAt(first).markOverdue();
        });
    var other =
        CompletableFuture.supplyAsync(() -> {
          await(start);
          return jobAt(second).markOverdue();
        });

    assertThat(one.get() + other.get()).isEqualTo(1);
    var stored = storedMark();
    assertThat(stored).isIn(Timestamp.from(first), Timestamp.from(second));
    assertThat(jobAt(second.plusSeconds(60)).markOverdue()).isZero();
    assertThat(storedMark()).isEqualTo(stored);
  }

  private static void await(CyclicBarrier barrier) {
    try {
      barrier.await();
    } catch (Exception interrupted) {
      throw new IllegalStateException(interrupted);
    }
  }
}
