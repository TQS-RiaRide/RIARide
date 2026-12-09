package com.riaride.maintenance.internal.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationInfo;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.core.io.ClassPathResource;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.postgresql.PostgreSQLContainer;

// Integration test (Failsafe): the migration that stores when a ticket went out of SLA (RIA-95), on
// PostgreSQL in Testcontainers, applied to tickets that exist before it. A ticket already closed at
// or after its deadline is marked at its resolution time; one closed in time, and one still open
// (which SlaBreachJob marks on its first run), are not. The database refuses a mark before the
// deadline or after the resolution, even if the domain is bypassed.
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class MaintenanceTicketOutOfSlaMigrationIT {

  private static final Instant OPENED_AT = Instant.parse("2026-11-28T08:00:00Z");
  private static final Instant DUE_AT = OPENED_AT.plus(Duration.ofHours(24));

  // Keycloak user id of the RodaLeve technician Bruno Costa.
  private static final String BRUNO = "3f2b8c1e-5d4a-4e6f-9a7b-1c2d3e4f5a6b";

  private final PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17-alpine");
  private JdbcTemplate jdbc;
  private UUID vehicleId;
  private UUID closedLate;
  private UUID closedAtDeadline;
  private UUID closedInTime;
  private UUID openOverdue;

  @BeforeAll
  void ticketsThatExistBeforeRia95() {
    postgres.start();
    var dataSource =
        new DriverManagerDataSource(
            postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword());
    jdbc = new JdbcTemplate(dataSource);
    flyway(dataSource, versionBeforeTheOutOfSlaMigration(dataSource)).migrate();
    var hubId = UUID.randomUUID();
    jdbc.update(
        """
        insert into hub (id, name, kind, latitude, longitude, capacity)
        values (?, 'Farol da Ria', 'TOURIST_SPOT', 40.64, -8.74, 6)
        """,
        hubId);
    vehicleId = UUID.randomUUID();
    jdbc.update(
        """
        insert into vehicle (id, code, type, status, hub_id, battery_pct)
        values (?, 'EB-911', 'E_BIKE', 'MAINTENANCE', ?, 80)
        """,
        vehicleId,
        hubId);
    closedLate = closedTicket(DUE_AT.plus(Duration.ofHours(6)));
    closedAtDeadline = closedTicket(DUE_AT);
    closedInTime = closedTicket(DUE_AT.minus(Duration.ofMinutes(1)));
    openOverdue = openTicket();
    flyway(dataSource, "latest").migrate();
  }

  @AfterAll
  void stopDatabase() {
    postgres.stop();
  }

  private UUID openTicket() {
    var id = UUID.randomUUID();
    jdbc.update(
        """
        insert into maintenance_ticket (id, vehicle_id, source, status, description, opened_at,
                                        sla_due_at)
        values (?, ?, 'OPERATOR', 'OPEN', 'Display does not turn on', ?, ?)
        """,
        id,
        vehicleId,
        Timestamp.from(OPENED_AT),
        Timestamp.from(DUE_AT));
    return id;
  }

  private UUID closedTicket(Instant resolvedAt) {
    var id = UUID.randomUUID();
    jdbc.update(
        """
        insert into maintenance_ticket (id, vehicle_id, source, status, description, opened_at,
                                        sla_due_at, technician_id, assigned_at, resolved_at)
        values (?, ?, 'OPERATOR', 'CLOSED', 'Display does not turn on', ?, ?, ?, ?, ?)
        """,
        id,
        vehicleId,
        Timestamp.from(OPENED_AT),
        Timestamp.from(DUE_AT),
        BRUNO,
        Timestamp.from(OPENED_AT.plus(Duration.ofMinutes(5))),
        Timestamp.from(resolvedAt));
    return id;
  }

  // RIA-95's migration is the first whose SQL, without its comments, names out_of_sla_at. Found by
  // content, so its version and name are free.
  private static String versionBeforeTheOutOfSlaMigration(DriverManagerDataSource dataSource) {
    var migrations = flyway(dataSource, "latest").info().all();
    for (var i = 1; i < migrations.length; i++) {
      if (sqlWithoutComments(migrations[i]).contains("out_of_sla_at")) {
        return migrations[i - 1].getVersion().getVersion();
      }
    }
    throw new IllegalStateException("No migration adds maintenance_ticket.out_of_sla_at");
  }

  private static String sqlWithoutComments(MigrationInfo migration) {
    try {
      var sql =
          new ClassPathResource("db/migration/" + migration.getScript())
              .getContentAsString(StandardCharsets.UTF_8);
      return sql.replaceAll("--[^\\n]*", "").replaceAll("(?s)/\\*.*?\\*/", "");
    } catch (IOException failure) {
      throw new UncheckedIOException(failure);
    }
  }

  private static Flyway flyway(DriverManagerDataSource dataSource, String target) {
    return Flyway.configure()
        .dataSource(dataSource)
        .locations("classpath:db/migration")
        .target(target)
        .load();
  }

  private Timestamp outOfSlaAt(UUID ticket) {
    return jdbc.queryForObject(
        "select out_of_sla_at from maintenance_ticket where id = ?", Timestamp.class, ticket);
  }

  @Requirement("RIA-95")
  @Test
  void shouldMarkTicketsClosedAtOrAfterTheirDeadlineAtTheirResolutionTime() {
    assertThat(outOfSlaAt(closedLate)).isEqualTo(Timestamp.from(DUE_AT.plus(Duration.ofHours(6))));
    assertThat(outOfSlaAt(closedAtDeadline)).isEqualTo(Timestamp.from(DUE_AT));
  }

  @Requirement("RIA-95")
  @Test
  void shouldNotMarkTicketsClosedInTimeOrStillOpen() {
    assertThat(outOfSlaAt(closedInTime)).isNull();
    assertThat(outOfSlaAt(openOverdue)).isNull();
  }

  @Requirement("RIA-95")
  @Test
  void shouldAcceptAMarkAtTheExactDeadline() {
    var ticket = openTicket();

    jdbc.update(
        "update maintenance_ticket set out_of_sla_at = ? where id = ?",
        Timestamp.from(DUE_AT),
        ticket);

    assertThat(outOfSlaAt(ticket)).isEqualTo(Timestamp.from(DUE_AT));
  }

  @Requirement("RIA-95")
  @Test
  void shouldRefuseAMarkBeforeTheDeadline() {
    var ticket = openTicket();

    assertThatThrownBy(() ->
            jdbc.update(
                "update maintenance_ticket set out_of_sla_at = ? where id = ?",
                Timestamp.from(DUE_AT.minusNanos(1000)),
                ticket))
        .isInstanceOf(DataIntegrityViolationException.class)
        .hasMessageContaining("ck_maintenance_ticket_out_of_sla_after_due");
  }

  @Requirement("RIA-95")
  @Test
  void shouldRefuseAMarkAfterTheResolutionOfAClosedTicket() {
    var ticket = closedTicket(DUE_AT.plus(Duration.ofHours(1)));

    assertThatThrownBy(() ->
            jdbc.update(
                "update maintenance_ticket set out_of_sla_at = ? where id = ?",
                Timestamp.from(DUE_AT.plus(Duration.ofHours(2))),
                ticket))
        .isInstanceOf(DataIntegrityViolationException.class)
        .hasMessageContaining("ck_maintenance_ticket_out_of_sla_by_resolution");
  }

  @Requirement("RIA-95")
  @Test
  void shouldIndexTheOpenTicketsNotYetMarkedByDeadline() {
    var definition =
        jdbc.queryForObject(
            "select indexdef from pg_indexes where indexname = 'ix_maintenance_ticket_sla_watch'",
            String.class);

    assertThat(definition).contains("(sla_due_at)").contains("OPEN").contains("out_of_sla_at");
  }
}
