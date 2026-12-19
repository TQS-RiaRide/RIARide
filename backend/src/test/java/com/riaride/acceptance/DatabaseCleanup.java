package com.riaride.acceptance;

import com.riaride.TestKeycloak;
import io.cucumber.java.After;
import io.cucumber.java.Before;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.JdbcTemplate;

// The one cleanup of the Cucumber scenarios (RIA-1109): before and after each scenario, every
// table is emptied except the reference data the migrations seed, which is put back to its seeded
// values. The tables are read from the database, and TRUNCATE ... CASCADE ignores foreign keys, so
// a new module's tables are cleaned with no hook of their own and no order to keep. The guests'
// Keycloak accounts go first, while their emails can still be read.
public class DatabaseCleanup {

  // Reference data: the hotels (V1), the base pass prices (V4), the default rule of use (V17)
  // and the default per-hotel allowed vehicle types (V35).
  private static final Set<String> SEEDED =
      Set.of(
          "flyway_schema_history",
          "hotel",
          "pass_price",
          "usage_rule",
          "hotel_vehicle_type_rule",
          "hotel_allowed_vehicle_type");
  private static final String SEEDED_RULE = "00000000-0000-0000-0000-000000000096";

  private final JdbcTemplate jdbc;

  public DatabaseCleanup(JdbcTemplate jdbc) {
    this.jdbc = jdbc;
  }

  // First before a scenario and last after it, so no other hook sees another scenario's rows.
  @Before(order = 0)
  @After(order = 0)
  public void emptyTheDatabase() {
    for (var email : jdbc.queryForList("select email from guest", String.class)) {
      TestKeycloak.deleteUsersWithEmail(email);
    }
    var tables =
        jdbc
            .queryForList(
                "select table_name from information_schema.tables"
                    + " where table_schema = current_schema() and table_type = 'BASE TABLE'",
                String.class)
            .stream()
            .filter(table -> !SEEDED.contains(table))
            .sorted()
            .collect(Collectors.joining(", "));
    jdbc.execute("truncate table " + tables + " cascade");
    jdbc.update("delete from usage_rule where id <> ?::uuid", SEEDED_RULE);
    jdbc.update(
        "update pass_price set price_cents = case pass_type"
            + " when 'ONE_DAY' then 1000 when 'THREE_DAY' then 2500 when 'STAY' then 4000 end,"
            + " deposit_cents = 5000");
    jdbc.update("delete from hotel_allowed_vehicle_type");
    jdbc.update("delete from hotel_vehicle_type_rule");
    jdbc.update(
        "insert into hotel_vehicle_type_rule (hotel_id, updated_at)"
            + " select id, timestamptz '1970-01-01 00:00:00+00' from hotel");
    jdbc.update(
        "insert into hotel_allowed_vehicle_type (hotel_id, vehicle_type)"
            + " select h.id, t.vehicle_type from hotel h"
            + " cross join (values ('E_BIKE'), ('E_SCOOTER')) as t(vehicle_type)");
  }
}
