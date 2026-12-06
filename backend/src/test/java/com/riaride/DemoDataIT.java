package com.riaride;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

// Integration test (Failsafe): the representative demo data of the `demo` profile (RIA-124), on a
// PostgreSQL of its own in Testcontainers, so the seed never reaches the database the other tests
// share. The seed applies after every migration and keeps the business rules (hub capacity, BR10;
// maintenance with a ticket or an operator's decision; routes from and back to a hotel), applying
// it again changes nothing, and it stays in step with the simulator's fleet, whose telemetry must
// reach these bikes.
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class DemoDataIT {

  private static final String SEED = "db/demo/R__demo_data.sql";
  private static final Path FLEET =
      Path.of("..", "simulator", "src", "riaride_simulator", "fleet.json");

  private final PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17-alpine");
  private JdbcTemplate jdbc;

  @BeforeAll
  void migrateWithTheDemoData() {
    postgres.start();
    var dataSource =
        new DriverManagerDataSource(
            postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword());
    jdbc = new JdbcTemplate(dataSource);
    // The locations application-demo.yml sets.
    Flyway.configure()
        .dataSource(dataSource)
        .locations("classpath:db/migration", "classpath:db/demo")
        .load()
        .migrate();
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
        .isEqualTo(6);
    assertThat(count("select count(*) from stay where status = 'ACTIVE'")).isEqualTo(4);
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
                       where s.route_id = r.id order by s.position limit 1) is distinct from r.hotel_id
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

  // Flyway applies the seed again whenever it changes: rows already there are kept as they are.
  @Test
  void shouldChangeNothingWhenAppliedAgain() throws IOException {
    var before = count("select count(*) from vehicle") + count("select count(*) from route_stop");

    jdbc.execute(new ClassPathResource(SEED).getContentAsString(StandardCharsets.UTF_8));

    assertThat(count("select count(*) from vehicle") + count("select count(*) from route_stop"))
        .isEqualTo(before);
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
