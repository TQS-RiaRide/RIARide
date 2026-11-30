package com.riaride.maintenance.internal.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationInfo;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.postgresql.PostgreSQLContainer;

// Integration test (Failsafe): the migration that gives a maintenance ticket its technician and the
// time of its assignment (RIA-93), on PostgreSQL in Testcontainers, applied to tickets opened
// before it (RIA-92). Those tickets stay assigned to nobody. The columns have the types of the
// design (technician_id like guest.keycloak_id, assigned_at a timestamptz), and a partial index on
// the open tickets serves the technician's list.
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class MaintenanceTicketTechnicianMigrationIT {

  private static final Instant OPENED_AT = Instant.parse("2026-11-30T08:00:00Z");

  private final PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17-alpine");
  private JdbcTemplate jdbc;
  private UUID ticketBefore;

  @BeforeAll
  void ticketsOpenedBeforeRia93() {
    postgres.start();
    var dataSource =
        new DriverManagerDataSource(
            postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword());
    jdbc = new JdbcTemplate(dataSource);
    flyway(dataSource, versionBeforeTheTechnicianMigration(dataSource)).migrate();
    var hubId = UUID.randomUUID();
    jdbc.update(
        """
        insert into hub (id, name, kind, latitude, longitude, capacity)
        values (?, 'Farol da Ria', 'TOURIST_SPOT', 40.64, -8.74, 6)
        """,
        hubId);
    var vehicleId = UUID.randomUUID();
    jdbc.update(
        """
        insert into vehicle (id, code, type, status, hub_id, battery_pct)
        values (?, 'EB-501', 'E_BIKE', 'MAINTENANCE', ?, 80)
        """,
        vehicleId,
        hubId);
    ticketBefore = UUID.randomUUID();
    jdbc.update(
        """
        insert into maintenance_ticket (id, vehicle_id, source, status, description, opened_at,
                                        sla_due_at)
        values (?, ?, 'OPERATOR', 'OPEN', 'Rear brake does not work', ?, ?)
        """,
        ticketBefore,
        vehicleId,
        Timestamp.from(OPENED_AT),
        Timestamp.from(OPENED_AT.plusSeconds(24 * 3600)));
    flyway(dataSource, "latest").migrate();
  }

  @AfterAll
  void stopDatabase() {
    postgres.stop();
  }

  // RIA-93's migration is the first whose SQL, without its comments, names technician_id (V14
  // only mentions it in a comment). Found by content, so its version and name are free.
  private static String versionBeforeTheTechnicianMigration(DriverManagerDataSource dataSource) {
    var migrations = flyway(dataSource, "latest").info().all();
    for (var i = 1; i < migrations.length; i++) {
      if (sqlWithoutComments(migrations[i]).contains("technician_id")) {
        return migrations[i - 1].getVersion().getVersion();
      }
    }
    throw new IllegalStateException("No migration adds maintenance_ticket.technician_id");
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

  @Requirement("RIA-93")
  @Test
  void shouldLeaveATicketOpenedBeforeTheMigrationAssignedToNobody() {
    var ticket =
        jdbc.queryForMap(
            "select status, technician_id, assigned_at from maintenance_ticket where id = ?",
            ticketBefore);

    assertThat(ticket)
        .containsEntry("status", "OPEN")
        .containsEntry("technician_id", null)
        .containsEntry("assigned_at", null);
  }

  // The same type as guest.keycloak_id, since both hold a Keycloak user id.
  @Requirement("RIA-93")
  @Test
  void shouldAddNullableColumnsWithTheTypesOfTheDesign() {
    var columns =
        jdbc.queryForList(
            """
            select column_name, data_type, character_maximum_length, is_nullable
            from information_schema.columns
            where table_name = 'maintenance_ticket'
              and column_name in ('technician_id', 'assigned_at')
            order by column_name
            """);

    assertThat(columns).hasSize(2);
    assertThat(columns.get(0))
        .containsEntry("column_name", "assigned_at")
        .containsEntry("data_type", "timestamp with time zone")
        .containsEntry("is_nullable", "YES");
    assertThat(columns.get(1))
        .containsEntry("column_name", "technician_id")
        .containsEntry("data_type", "character varying")
        .containsEntry("character_maximum_length", 36)
        .containsEntry("is_nullable", "YES");
  }

  @Requirement("RIA-93")
  @Test
  void shouldIndexTheOpenTicketsByTechnicianAndDeadline() {
    var indexes =
        jdbc.queryForList(
            "select indexdef from pg_indexes where tablename = 'maintenance_ticket'", String.class);

    assertThat(indexes)
        .anySatisfy(index ->
            assertThat(index)
                .contains("(technician_id, sla_due_at)")
                .contains("WHERE")
                .contains("'OPEN'"));
  }
}
