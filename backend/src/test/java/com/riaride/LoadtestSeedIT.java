package com.riaride;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.postgresql.PostgreSQLContainer;

// Integration test (Failsafe): the data of the k6 book-and-start load test (infra/loadtest/), on a
// PostgreSQL of its own in Testcontainers that also holds the demo data, as staging does. Running
// remove.sql then seed.sql is the reset before each run: every virtual user gets a guest with an
// active stay, an inactive stay pass and a bookable bike of its own, whatever a broken run left
// behind. remove.sql alone is the cleanup after a run, and it touches no other row.
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class LoadtestSeedIT {

  private static final Path LOADTEST = Path.of("..", "infra", "loadtest");
  private static final int VIRTUAL_USERS = 50;
  // The tables DemoDataIT checks the demo seed writes.
  private static final List<String> SEEDED_TABLES =
      List.of(
          "hub",
          "vehicle",
          "maintenance_ticket",
          "stay",
          "guest",
          "pass",
          "reservation",
          "trip",
          "payment",
          "suggested_route",
          "route_stop");
  private static final String LOADTEST_VEHICLES = "select id from vehicle where code like 'LT-%'";
  private static final String LOADTEST_PASSES =
      """
      select p.id from pass p join guest g on g.id = p.guest_id
      where g.email like 'loadtest.%@example.test'
      """;

  private final PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17-alpine");
  private DriverManagerDataSource dataSource;
  private JdbcTemplate jdbc;
  private Map<String, Integer> beforeAnyLoadtestData;

  @BeforeAll
  void migrateWithTheDemoData() {
    postgres.start();
    dataSource =
        new DriverManagerDataSource(
            postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword());
    jdbc = new JdbcTemplate(dataSource);
    Flyway.configure()
        .dataSource(dataSource)
        .locations("classpath:db/migration", "classpath:db/demo")
        .load()
        .migrate();
    beforeAnyLoadtestData = rowCounts();
  }

  @AfterAll
  void stopDatabase() {
    postgres.stop();
  }

  @Test
  void shouldGiveEveryVirtualUserAGuestWithAnActiveStayAndAUsablePass() {
    reset();

    assertEveryVirtualUserHasAGuestWithAnActiveStayAndAUsablePass();
  }

  @Test
  void shouldGiveEveryVirtualUserItsOwnBookableBike() {
    reset();

    assertEveryVirtualUserHasItsOwnBookableBike();
  }

  // The hotel KPIs count trips started at a hub of the hotel (RIA-122): tourist spots belong to no
  // hotel, so the load test's trips never reach them. Every bike fits on any of the five hubs.
  @Test
  void shouldKeepLoadtestTripsOutOfTheHotelKpis() {
    reset();

    assertThat(
            jdbc.queryForList(
                "select kind, hotel_id is null as no_hotel, capacity from hub"
                    + " where name like 'Load test hub %'"))
        .hasSize(5)
        .allSatisfy(hub -> {
          assertThat(hub).containsEntry("kind", "TOURIST_SPOT").containsEntry("no_hotel", true);
          assertThat((Integer) hub.get("capacity")).isGreaterThanOrEqualTo(VIRTUAL_USERS);
        });
  }

  @Test
  void shouldRestoreTheStartingStateWhenSeededAgainAfterARun() {
    reset();
    leaveABrokenRunBehind();

    reset();

    assertEveryVirtualUserHasAGuestWithAnActiveStayAndAUsablePass();
    assertEveryVirtualUserHasItsOwnBookableBike();
    assertThat(
            count(
                "select count(*) from trip where vehicle_id in (%s) or pass_id in (%s)"
                    .formatted(LOADTEST_VEHICLES, LOADTEST_PASSES)))
        .isZero();
    assertThat(
            count(
                "select count(*) from reservation where vehicle_id in (%s) or pass_id in (%s)"
                    .formatted(LOADTEST_VEHICLES, LOADTEST_PASSES)))
        .isZero();
    assertThat(
            count("select count(*) from payment where pass_id in (%s)".formatted(LOADTEST_PASSES)))
        .isZero();
    assertThat(
            count(
                "select count(*) from maintenance_ticket where vehicle_id in (%s)"
                    .formatted(LOADTEST_VEHICLES)))
        .isZero();
  }

  @Test
  void shouldRemoveOnlyLoadtestRowsAndKeepTheDemoData() {
    reset();
    leaveABrokenRunBehind();

    remove();

    assertThat(rowCounts()).isEqualTo(beforeAnyLoadtestData);
    assertThat(count("select count(*) from hub where name like 'Load test hub %'")).isZero();
    assertThat(count("select count(*) from vehicle where code like 'LT-%'")).isZero();
    assertThat(count("select count(*) from guest where email like 'loadtest.%@example.test'"))
        .isZero();
    assertThat(count("select count(*) from stay where stay_code like 'LDTST%'")).isZero();
  }

  @Test
  void shouldApplyTheSeedTwiceWithoutError() {
    assertThatCode(
            () -> {
              reset();
              reset();
            })
        .doesNotThrowAnyException();
  }

  private void assertEveryVirtualUserHasAGuestWithAnActiveStayAndAUsablePass() {
    assertThat(count("select count(*) from guest where email like 'loadtest.%@example.test'"))
        .isEqualTo(VIRTUAL_USERS);
    assertThat(
            count(
                """
                select count(*) from guest g join stay s on s.id = g.stay_id
                where g.email like 'loadtest.%@example.test'
                  and s.status = 'ACTIVE' and s.check_in <= current_date
                  and s.check_out > current_date
                  and (select count(*) from pass p where p.guest_id = g.id) = 1
                  and exists (select 1 from pass p where p.guest_id = g.id
                              and p.status = 'INACTIVE' and p.pass_type = 'STAY'
                              and p.stay_ends_at > now())
                """))
        .isEqualTo(VIRTUAL_USERS);
  }

  private void assertEveryVirtualUserHasItsOwnBookableBike() {
    var expectedCodes =
        IntStream.rangeClosed(1, VIRTUAL_USERS).mapToObj("LT-%03d"::formatted).toList();
    assertThat(
            jdbc.queryForList(
                """
                select v.code from vehicle v join hub h on h.id = v.hub_id
                where v.code like 'LT-%' and v.status = 'AVAILABLE' and v.battery_pct >= 20
                  and h.name like 'Load test hub %'
                  and not exists (select 1 from maintenance_ticket t
                                  where t.vehicle_id = v.id and t.status = 'OPEN')
                """,
                String.class))
        .containsExactlyInAnyOrderElementsOf(expectedCodes);
  }

  // What a run stopped half-way leaves: LT-001 ended a trip with overtime on an activated pass,
  // LT-002 is still starting on a held booking, and LT-003 reported a fault.
  private void leaveABrokenRunBehind() {
    jdbc.update(
        """
        update pass set status = 'ACTIVE', activated_at = now() - interval '4 hours',
                        expires_at = stay_ends_at
        where guest_id = (select id from guest where email = 'loadtest.001@example.test')
        """);
    jdbc.update(
        """
        insert into reservation (id, pass_id, vehicle_id, vehicle_code, hub_id, status,
                                 created_at, expires_at)
        select gen_random_uuid(), p.id, v.id, v.code, v.hub_id, 'USED',
               now() - interval '4 hours', now() - interval '4 hours' + interval '15 minutes'
        from vehicle v, pass p join guest g on g.id = p.guest_id
        where v.code = 'LT-001' and g.email = 'loadtest.001@example.test'
        """);
    jdbc.update(
        """
        insert into trip (id, guest_id, pass_id, reservation_id, vehicle_id, vehicle_code, hub_id,
                          status, requested_at, started_at, ended_at, end_hub_id, overtime_cents)
        select gen_random_uuid(), p.guest_id, r.pass_id, r.id, r.vehicle_id, r.vehicle_code,
               r.hub_id, 'ENDED', now() - interval '4 hours', now() - interval '4 hours',
               now() - interval '30 minutes', r.hub_id, 400
        from reservation r join pass p on p.id = r.pass_id
        where r.vehicle_code = 'LT-001'
        """);
    jdbc.update(
        """
        insert into payment (id, pass_id, kind, amount_cents, status, provider_ref,
                             idempotency_key)
        select gen_random_uuid(), t.pass_id, 'OVERTIME', 400, 'SUCCEEDED', 'pi_loadtest',
               'trip-' || t.id || ':overtime'
        from trip t where t.vehicle_code = 'LT-001'
        """);
    jdbc.update(
        """
        insert into reservation (id, pass_id, vehicle_id, vehicle_code, hub_id, status,
                                 created_at, expires_at)
        select gen_random_uuid(), p.id, v.id, v.code, v.hub_id, 'ACTIVE',
               now(), now() + interval '15 minutes'
        from vehicle v, pass p join guest g on g.id = p.guest_id
        where v.code = 'LT-002' and g.email = 'loadtest.002@example.test'
        """);
    jdbc.update(
        """
        insert into trip (id, guest_id, pass_id, reservation_id, vehicle_id, vehicle_code, hub_id,
                          status, requested_at)
        select gen_random_uuid(), p.guest_id, r.pass_id, r.id, r.vehicle_id, r.vehicle_code,
               r.hub_id, 'STARTING', now()
        from reservation r join pass p on p.id = r.pass_id
        where r.vehicle_code = 'LT-002'
        """);
    jdbc.update("update vehicle set status = 'RESERVED' where code = 'LT-002'");
    jdbc.update(
        """
        insert into maintenance_ticket (id, vehicle_id, source, status, description, opened_at,
                                        sla_due_at, fault_message_id, fault_code)
        select gen_random_uuid(), id, 'TELEMETRY', 'OPEN', 'Brake fault', now(),
               now() + interval '24 hours', gen_random_uuid(), 'BRAKE'
        from vehicle where code = 'LT-003'
        """);
    jdbc.update("update vehicle set status = 'MAINTENANCE' where code = 'LT-003'");
  }

  // The reset before each run: both files in one transaction, as loadtest_apply_sql runs them.
  private void reset() {
    inOneTransaction(sql("remove.sql") + "\n" + sql("seed.sql"));
  }

  // The cleanup after a run.
  private void remove() {
    inOneTransaction(sql("remove.sql"));
  }

  private void inOneTransaction(String script) {
    new TransactionTemplate(new DataSourceTransactionManager(dataSource))
        .executeWithoutResult(transaction -> jdbc.execute(script));
  }

  private static String sql(String file) {
    try {
      return Files.readString(LOADTEST.resolve(file));
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  private int count(String sql) {
    return jdbc.queryForObject(sql, Integer.class);
  }

  private Map<String, Integer> rowCounts() {
    Map<String, Integer> counts = new HashMap<>();
    for (var table : SEEDED_TABLES) {
      counts.put(table, count("select count(*) from " + table));
    }
    return counts;
  }
}
