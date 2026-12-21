package com.riaride;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.beans.factory.config.YamlPropertiesFactoryBean;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

// Integration test (Failsafe): the representative demo data of the `demo` profile (RIA-124), on a
// PostgreSQL of its own in Testcontainers, so the seed never reaches the database the other tests
// share. The seed applies after every migration and keeps the business rules (hub capacity, BR10;
// maintenance with a ticket or an operator's decision; routes from and back to a hotel; trips
// within their pass, one at a time per bike and per pass; overtime and deposits as the jobs would
// record them), gives every hotel last month's KPIs, applying it again changes nothing, and it
// stays in step with the simulator's fleet, whose telemetry must reach these bikes. Weeks later,
// the refresh of a running stack (RIA-1144) keeps the stays and guest.demo's pass going and adds
// each month that ends.
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class DemoDataIT {

  private static final String SEED = "db/demo/R__demo_data.sql";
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
  // Last month in Vila Ria, as the KPIs read it (RIA-122).
  private static final String LAST_MONTH =
      """
      (date_trunc('month', now() at time zone 'Europe/Lisbon') - interval '1 month')
          at time zone 'Europe/Lisbon'
      """;
  private static final String THIS_MONTH =
      "date_trunc('month', now() at time zone 'Europe/Lisbon') at time zone 'Europe/Lisbon'";
  private static final Path FLEET =
      Path.of("..", "simulator", "src", "riaride_simulator", "fleet.json");

  private final PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17-alpine");
  private DriverManagerDataSource dataSource;
  private JdbcTemplate jdbc;

  @BeforeAll
  void migrateWithTheDemoData() {
    postgres.start();
    dataSource =
        new DriverManagerDataSource(
            postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword());
    jdbc = new JdbcTemplate(dataSource);
    Flyway.configure().dataSource(dataSource).locations(demoProfileLocations()).load().migrate();
  }

  // The Flyway locations application-demo.yml sets, so a typo there fails this test too.
  private static String[] demoProfileLocations() {
    var yaml = new YamlPropertiesFactoryBean();
    yaml.setResources(new ClassPathResource("application-demo.yml"));
    return yaml.getObject().getProperty("spring.flyway.locations").split(",\\s*");
  }

  @AfterAll
  void stopDatabase() {
    postgres.stop();
  }

  private int count(String sql) {
    return jdbc.queryForObject(sql, Integer.class);
  }

  @Test
  void shouldLoadHubsBikesTicketsStaysAndRoutes() {
    assertThat(count("select count(*) from hub")).isEqualTo(8);
    assertThat(count("select count(*) from vehicle")).isEqualTo(45);
    assertThat(count("select count(*) from maintenance_ticket where status = 'OPEN'")).isEqualTo(3);
    assertThat(count("select count(*) from maintenance_ticket where status = 'CLOSED'"))
        .isEqualTo(24);
    assertThat(count("select count(*) from stay where status = 'ACTIVE'")).isEqualTo(4);
    assertThat(count("select count(*) from stay where status = 'CHECKED_OUT'")).isEqualTo(46);
    assertThat(count("select count(*) from pass")).isEqualTo(46);
    assertThat(count("select count(*) from trip where status = 'ENDED'")).isEqualTo(137);
    assertThat(count("select count(*) from suggested_route")).isEqualTo(3);
  }

  // The lifecycle states a dashboard shows, and bikes on both sides of BR12's 20 %.
  @Test
  void shouldHaveBikesInEveryStateADemoShows() {
    assertThat(jdbc.queryForList("select distinct status from vehicle", String.class))
        .containsExactlyInAnyOrder("AVAILABLE", "MAINTENANCE", "RETIRED");
    assertThat(
            count("select count(*) from vehicle where status = 'AVAILABLE' and battery_pct < 20"))
        .isPositive();
    assertThat(
            count("select count(*) from vehicle where status = 'AVAILABLE' and battery_pct >= 20"))
        .isPositive();
    assertThat(
            count("select count(*) from vehicle where status = 'RETIRED' and hub_id is not null"))
        .isZero();
  }

  // BR10: no hub holds more bikes than its capacity; one is full, for the demo.
  @Test
  void shouldKeepEveryHubWithinItsCapacity() {
    assertThat(
            count(
                """
                select count(*) from hub h
                where (select count(*) from vehicle v where v.hub_id = h.id) > h.capacity
                """))
        .isZero();
    assertThat(
            count(
                """
                select count(*) from hub h
                where (select count(*) from vehicle v where v.hub_id = h.id) = h.capacity
                """))
        .isPositive();
  }

  // A bike in maintenance has an open ticket, or an operator deactivated it (RIA-91, RIA-92).
  @Test
  void shouldGiveEveryBikeInMaintenanceAReason() {
    assertThat(
            count(
                """
                select count(*) from vehicle v
                where v.status = 'MAINTENANCE' and not v.deactivated_by_operator
                  and not exists (select 1 from maintenance_ticket t
                                  where t.vehicle_id = v.id and t.status = 'OPEN')
                """))
        .isZero();
  }

  // RIA-115: a route starts at a hub of its hotel and comes back to the same hotel.
  @Test
  void shouldStartAndEndEveryRouteAtItsHotel() {
    assertThat(
            count(
                """
                select count(*) from suggested_route r
                where (select h.hotel_id from route_stop s join hub h on h.id = s.hub_id
                       where s.route_id = r.id order by s.position limit 1)
                         is distinct from r.hotel_id
                   or (select h.hotel_id from route_stop s join hub h on h.id = s.hub_id
                       where s.route_id = r.id order by s.position desc limit 1)
                      is distinct from r.hotel_id
                """))
        .isZero();
  }

  // create-dev-users.sh links guest.demo; its stay is active today.
  @Test
  void shouldGiveGuestDemoAnActiveStay() {
    assertThat(
            count(
                """
                select count(*) from guest g join stay s on s.id = g.stay_id
                where g.keycloak_id = 'demo-guest' and s.status = 'ACTIVE'
                  and s.check_in <= current_date and s.check_out > current_date
                """))
        .isEqualTo(1);
  }

  // Flyway applies the seed again whenever it changes: rows already there are kept as they are, in
  // every table it writes.
  @Test
  void shouldChangeNothingWhenAppliedAgain() throws IOException {
    Map<String, Integer> before = rowCounts();

    jdbc.execute(new ClassPathResource(SEED).getContentAsString(StandardCharsets.UTF_8));

    assertThat(rowCounts()).isEqualTo(before);
  }

  // RIA-1149: Flyway applies the seed again whenever it changes. A hub or a route removed in the
  // platform stays removed, and a route edited there keeps its new stops.
  @Test
  void shouldNotBringBackRemovedHubsAndRoutesOrUndoEdits() throws IOException {
    var seed = new ClassPathResource(SEED).getContentAsString(StandardCharsets.UTF_8);
    var edited = "a3dff3c9-5219-5ba3-abce-0f066b7c5281";
    var deleted = "ce1898dc-39d1-5722-b285-51d1c096de90";
    var removedHub = "ffe00f04-7df3-5623-ad22-945760eec5f0";
    new TransactionTemplate(new DataSourceTransactionManager(dataSource))
        .executeWithoutResult(status -> {
          status.setRollbackOnly();
          jdbc.update("delete from route_stop where route_id = ?::uuid and position > 2", edited);
          jdbc.update("update suggested_route set removed_at = now() where id = ?::uuid", deleted);
          jdbc.update("update hub set removed_at = now() where id = ?::uuid", removedHub);

          jdbc.execute(seed);

          assertThat(count("select count(*) from route_stop where route_id = '" + edited + "'"))
              .isEqualTo(3);
          assertThat(count("select count(*) from suggested_route where removed_at is null"))
              .isEqualTo(2);
          assertThat(count("select count(*) from hub where removed_at is null")).isEqualTo(7);
          assertThat(count("select count(*) from hub")).isEqualTo(8);
        });
  }

  private Map<String, Integer> rowCounts() {
    Map<String, Integer> counts = new HashMap<>();
    for (var table : SEEDED_TABLES) {
      counts.put(table, count("select count(*) from " + table));
    }
    return counts;
  }

  // RIA-117 and RIA-118: guest.demo has an active stay pass, valid until the end of the stay, and
  // two trips yesterday, one with its overtime charged.
  @Test
  void shouldGiveGuestDemoAnActivePassWithPastTripsAndCharges() {
    var pass =
        jdbc.queryForMap(
            """
            select p.pass_type, p.status, p.deposit_status,
                   p.expires_at = p.stay_ends_at as until_stay_end,
                   p.stay_ends_at = (s.check_out + 1)::timestamp at time zone 'Europe/Lisbon'
                       as stay_end_after_check_out
            from pass p join guest g on g.id = p.guest_id join stay s on s.id = g.stay_id
            where g.keycloak_id = 'demo-guest'
            """);
    assertThat(pass)
        .containsEntry("pass_type", "STAY")
        .containsEntry("status", "ACTIVE")
        .containsEntry("deposit_status", "HELD")
        .containsEntry("until_stay_end", true)
        .containsEntry("stay_end_after_check_out", true);
    assertThat(
            count(
                """
                select count(*) from trip t join guest g on g.id = t.guest_id
                where g.keycloak_id = 'demo-guest' and t.status = 'ENDED'
                """))
        .isEqualTo(2);
    assertThat(
            count(
                """
                select count(*) from payment pm join trip t
                  on pm.idempotency_key = 'trip-' || t.id || ':overtime'
                join guest g on g.id = t.guest_id
                where g.keycloak_id = 'demo-guest' and pm.status = 'SUCCEEDED'
                  and pm.amount_cents = t.overtime_cents and t.overtime_cents > 0
                """))
        .isEqualTo(1);
  }

  // BR2, BR4, BR6: a trip starts while its pass is valid, and neither a bike nor a pass is on two
  // trips at once.
  @Test
  void shouldKeepEveryTripWithinItsPassAndOneAtATime() {
    assertThat(
            count(
                """
                select count(*) from trip t join pass p on p.id = t.pass_id
                where t.started_at < p.activated_at or t.started_at >= p.expires_at
                   or t.ended_at > now()
                """))
        .isZero();
    assertThat(
            count(
                """
                select count(*) from trip a join trip b
                  on (a.vehicle_id = b.vehicle_id or a.pass_id = b.pass_id) and a.id < b.id
                 and a.started_at < b.ended_at and b.started_at < a.ended_at
                """))
        .isZero();
  }

  // BR7 and RIA-88: overtime is 2.00 EUR per started 15 minutes after 3 hours, and each trip with
  // overtime has its charge recorded under the key the charge listener uses.
  @Test
  void shouldRecordOvertimeAsTheChargeListenerWould() {
    assertThat(
            count(
                """
                select count(*) from trip
                where overtime_cents <> greatest(0, ceil(
                    (extract(epoch from ended_at - started_at) / 60 - 180) / 15.0)) * 200
                """))
        .isZero();
    assertThat(
            count(
                """
                select count(*) from trip t
                left join payment pm on pm.idempotency_key = 'trip-' || t.id || ':overtime'
                where (t.overtime_cents > 0) <> (pm.id is not null)
                   or pm.amount_cents <> t.overtime_cents
                """))
        .isZero();
    assertThat(count("select count(*) from payment where kind = 'OVERTIME' and status = 'FAILED'"))
        .isEqualTo(1);
  }

  // BR3 and RIA-114: each pass was bought for its price and deposit; each closed pass had its
  // deposit settled, refunded less the overtime left unpaid, under the refund job's key.
  @Test
  void shouldSettleEveryClosedPassDepositAsTheRefundJobWould() {
    assertThat(
            count(
                """
                select count(*) from pass p
                where (select count(*) from payment pm
                       where pm.pass_id = p.id and pm.kind = 'PURCHASE'
                         and pm.amount_cents = p.price_cents + p.deposit_cents) <> 1
                """))
        .isZero();
    assertThat(
            count("select count(*) from pass where status = 'CLOSED' and deposit_status = 'HELD'"))
        .isZero();
    assertThat(
            count(
                """
                select count(*) from pass p
                where p.status = 'CLOSED' and p.deposit_status = 'REFUNDED'
                  and (p.deposit_refunded_cents <> p.deposit_cents - coalesce(
                         (select sum(pm.amount_cents) from payment pm join trip t
                            on pm.idempotency_key = 'trip-' || t.id || ':overtime'
                          where t.pass_id = p.id and pm.status = 'FAILED'), 0)
                       or not exists (select 1 from payment pm
                                      where pm.idempotency_key = 'pass-' || p.id || ':deposit'
                                        and pm.status = 'SUCCEEDED'
                                        and pm.amount_cents = p.deposit_refunded_cents))
                """))
        .isZero();
    assertThat(
            count(
                """
                select count(*) from pass
                where deposit_status = 'REFUNDED' and deposit_refunded_cents < deposit_cents
                """))
        .isEqualTo(1);
    assertThat(count("select count(*) from pass where deposit_status = 'REFUND_FAILED'"))
        .isEqualTo(1);
  }

  // RIA-122: every hotel has last month's four KPIs to show: bikes in the fleet all month, trips
  // started at its hub, and tickets closed on its bikes, on time and late.
  @Test
  void shouldGiveEveryHotelLastMonthsKpis() {
    assertThat(count("select count(*) from vehicle where created_at >= " + LAST_MONTH)).isZero();
    var perHotel =
        jdbc.queryForList(
            """
            select h.hotel_id,
                   (select count(*) from trip t join hub th on th.id = t.hub_id
                    where th.hotel_id = h.hotel_id
                      and t.started_at >= %1$s and t.started_at < %2$s) as trips,
                   (select count(*) from maintenance_ticket mt
                     join vehicle v on v.id = mt.vehicle_id
                    join hub vh on vh.id = v.hub_id
                    where vh.hotel_id = h.hotel_id
                      and mt.resolved_at >= %1$s and mt.resolved_at < %2$s
                      and mt.resolved_at <= mt.sla_due_at) as on_time,
                   (select count(*) from maintenance_ticket mt
                     join vehicle v on v.id = mt.vehicle_id
                    join hub vh on vh.id = v.hub_id
                    where vh.hotel_id = h.hotel_id
                      and mt.resolved_at >= %1$s and mt.resolved_at < %2$s
                      and mt.resolved_at > mt.sla_due_at) as late
            from hub h where h.kind = 'HOTEL'
            """
                .formatted(LAST_MONTH, THIS_MONTH));
    assertThat(perHotel).hasSize(3);
    for (var hotel : perHotel) {
      assertThat(hotel)
          .as("hotel %s", hotel.get("hotel_id"))
          .hasEntrySatisfying("trips", trips -> assertThat((Long) trips).isPositive())
          .hasEntrySatisfying("on_time", onTime -> assertThat((Long) onTime).isPositive())
          .hasEntrySatisfying("late", late -> assertThat((Long) late).isPositive());
    }
  }

  // Turning the profile off needs `down -v` (infra/README.md): on a database with the demo data, a
  // backend without the `demo` profile finds an applied migration it cannot resolve, and Flyway's
  // validation, which runs before every migrate, fails.
  @Test
  void shouldNotValidateWithoutTheDemoProfileOnceTheDataIsLoaded() {
    var withoutDemo =
        Flyway.configure().dataSource(dataSource).locations("classpath:db/migration").load();

    assertThat(withoutDemo.validateWithResult().validationSuccessful).isFalse();
  }

  // Hotel managers read stays through the domain, which refuses a code outside its alphabet.
  @Test
  void shouldGiveEveryStayAValidCode() {
    assertThat(jdbc.queryForList("select stay_code from stay", String.class))
        .allSatisfy(code -> assertThat(code).matches("[A-HJ-NP-Z2-9]{8}"));
  }

  // RIA-1144: two weeks after loading, the demo stays and guest.demo's stay pass would be over.
  @Test
  void shouldKeepTheDemoStaysAndPassGoingWhenRefreshedWeeksLater() {
    rollingBack(() -> {
      jdbc.update(
          """
          update stay set check_in = current_date - 20, check_out = current_date - 1
          where status = 'ACTIVE'
          """);
      jdbc.update(
          """
          update pass set expires_at = now() - interval '1 day',
                          stay_ends_at = now() - interval '1 day'
          where status = 'ACTIVE'
          """);

      new DemoDataRefresher(jdbc).refresh();

      assertThat(
              count(
                  """
                  select count(*) from stay
                  where status = 'ACTIVE' and check_out > current_date + 7
                  """))
          .isEqualTo(4);
      assertThat(
              count(
                  """
                  select count(*) from pass p
                  join guest g on g.id = p.guest_id join stay s on s.id = g.stay_id
                  where g.keycloak_id = 'demo-guest' and p.status = 'ACTIVE'
                    and p.expires_at > now() and p.expires_at = p.stay_ends_at
                    and p.stay_ends_at =
                        (s.check_out + 1)::timestamp at time zone 'Europe/Lisbon'
                  """))
          .isEqualTo(1);
    });
  }

  // RIA-1144, RIA-122: once a month is over, it is the one the KPI page shows.
  @Test
  void shouldAddTheMonthThatEndedWhenTheMonthRollsOver() {
    rollingBack(() -> {
      jdbc.update(
          """
          update maintenance_ticket set technician_id = 'linked-technician'
          where technician_id = 'demo-technician'
          """);
      jdbc.queryForObject(
          "select set_config('riaride.demo_now', (now() + interval '1 month')::text, true)",
          String.class);

      new DemoDataRefresher(jdbc).refresh();
      Map<String, Integer> afterRollOver = rowCounts();
      new DemoDataRefresher(jdbc).refresh();

      assertThat(rowCounts()).isEqualTo(afterRollOver);
      assertThat(afterRollOver).containsEntry("pass", 91).containsEntry("trip", 272);
      assertThat(count("select count(*) from maintenance_ticket where status = 'CLOSED'"))
          .isEqualTo(42);
      assertThat(
              count(
                  """
                  select count(*) from maintenance_ticket
                  where technician_id = 'demo-technician'
                  """))
          .isZero();
      assertThat(jdbc.queryForList("select stay_code from stay", String.class))
          .allSatisfy(code -> assertThat(code).matches("[A-HJ-NP-Z2-9]{8}"));
    });
  }

  // RIA-3832: a stack loaded before the ids carried the month holds last month's tickets and guests
  // under the older ids; applying the seed must not add them a second time.
  @Test
  void shouldNotAddLastMonthAgainWhenItWasLoadedUnderOlderIds() {
    rollingBack(() -> {
      jdbc.execute("set local session_replication_role = replica");
      jdbc.update(
          """
          update maintenance_ticket set id = md5('legacy-ticket:' || id)::uuid
          where status = 'CLOSED' and opened_at >= %s and opened_at < %s
          """
              .formatted(LAST_MONTH, THIS_MONTH));
      jdbc.update(
          """
          update guest
          set id = md5('riaride-demo:guest:' || substring(email from 'past(\\d+)\\.'))::uuid
          where email like 'guest.past%'
          """);
      jdbc.execute("set local session_replication_role = origin");
      Map<String, Integer> before = rowCounts();

      new DemoDataRefresher(jdbc).refresh();

      assertThat(rowCounts()).isEqualTo(before);
    });
  }

  // Runs the steps in a transaction that is rolled back, so the other tests see the loaded data.
  private void rollingBack(ThrowingCallable steps) {
    new TransactionTemplate(new DataSourceTransactionManager(dataSource))
        .executeWithoutResult(transaction -> {
          transaction.setRollbackOnly();
          assertThatCode(steps).doesNotThrowAnyException();
        });
  }

  // The simulator reports telemetry for the bikes in its fleet.json (simulator/README.md): every
  // hub there is a demo hub with the same id, and every bike is a demo bike at the same hub.
  @Test
  void shouldMatchTheSimulatorsFleet() throws IOException {
    var fleet = JsonMapper.builder().build().readTree(Files.readString(FLEET));
    var hubs = new HashSet<String>(jdbc.queryForList("select id::text from hub", String.class));
    Map<String, String> bikeHubs = new HashMap<>();
    jdbc.query(
        "select code, hub_id::text as hub from vehicle where status <> 'RETIRED'",
        row -> {
          bikeHubs.put(row.getString("code"), row.getString("hub"));
        });

    Set<String> fleetHubs = new HashSet<>();
    for (JsonNode hub : fleet.get("hubs")) {
      fleetHubs.add(hub.get("id").asString());
    }
    assertThat(hubs).containsAll(fleetHubs);
    for (JsonNode bike : fleet.get("vehicles")) {
      var code = bike.get("id").asString();
      assertThat(bikeHubs).as("bike %s", code).containsEntry(code, bike.get("hubId").asString());
    }
    assertThat(fleet.get("vehicles").size()).isEqualTo(bikeHubs.size());
  }
}
