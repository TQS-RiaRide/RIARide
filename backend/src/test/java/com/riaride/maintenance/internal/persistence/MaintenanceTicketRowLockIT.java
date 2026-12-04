package com.riaride.maintenance.internal.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.riaride.RowLocks;
import com.riaride.TestcontainersConfiguration;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

// Integration test (Failsafe): findByIdForUpdate really locks the ticket's row (RIA-93), on
// PostgreSQL in Testcontainers, so two assignments of one ticket are serialized. The ticket is
// committed first (no test transaction), then loaded in a transaction that stays open while a
// second connection asks for the same row with NOWAIT. A plain findById in the same situation
// leaves the row free, which shows the check tells the two apart.
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(TestcontainersConfiguration.class)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class MaintenanceTicketRowLockIT {

  private static final UUID HUB = UUID.fromString("00000000-0000-0000-0000-00000000a493");
  private static final String LOCK_TICKET =
      "select id from maintenance_ticket where id = ? for update nowait";

  @Autowired private MaintenanceTicketRepository tickets;

  @Autowired private JdbcTemplate jdbc;

  @Autowired private DataSource dataSource;

  @Autowired private PlatformTransactionManager transactionManager;

  private UUID ticketId;

  @BeforeEach
  void committedTicket() {
    cleanUp();
    jdbc.update(
        """
        insert into hub (id, name, kind, hotel_id, latitude, longitude, capacity)
        values (?, 'Farol – RIA-93 row lock test hub', 'TOURIST_SPOT', null, 40.64, -8.74, 5)
        """,
        HUB);
    var vehicleId = UUID.randomUUID();
    jdbc.update(
        """
        insert into vehicle (id, code, type, status, hub_id, battery_pct)
        values (?, 'RIA93K-1', 'E_BIKE', 'MAINTENANCE', ?, 80)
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
        where vehicle_id in (select id from vehicle where code like 'RIA93K-%')
        """);
    jdbc.update("delete from vehicle where code like 'RIA93K-%'");
    jdbc.update("delete from hub where id = ?", HUB);
  }

  @Requirement("RIA-93")
  @Test
  void shouldLockTheTicketRowUntilTheTransactionEnds() {
    var lockedDuringTransaction =
        new TransactionTemplate(transactionManager)
            .execute(status -> {
              assertThat(tickets.findByIdForUpdate(ticketId)).isPresent();
              return RowLocks.isLocked(dataSource, LOCK_TICKET, ticketId);
            });

    assertThat(lockedDuringTransaction).isTrue();
    assertThat(RowLocks.isLocked(dataSource, LOCK_TICKET, ticketId)).isFalse();
  }

  // The control case: reading the ticket without the lock leaves the row free.
  @Requirement("RIA-93")
  @Test
  void shouldLeaveTheRowFreeWhenTheTicketIsReadWithoutTheLock() {
    var lockedDuringTransaction =
        new TransactionTemplate(transactionManager)
            .execute(status -> {
              assertThat(tickets.findById(ticketId)).isPresent();
              return RowLocks.isLocked(dataSource, LOCK_TICKET, ticketId);
            });

    assertThat(lockedDuringTransaction).isFalse();
  }
}
