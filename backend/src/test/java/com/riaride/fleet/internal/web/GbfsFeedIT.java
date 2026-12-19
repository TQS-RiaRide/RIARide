package com.riaride.fleet.internal.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.jayway.jsonpath.JsonPath;
import com.networknt.schema.Error;
import com.networknt.schema.InputFormat;
import com.networknt.schema.Schema;
import com.networknt.schema.SchemaRegistry;
import com.networknt.schema.SchemaRegistryConfig;
import com.networknt.schema.SpecificationVersion;
import com.riaride.IntegrationTest;
import com.riaride.TestRows;
import java.io.IOException;
import java.net.URI;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

// Integration test (Failsafe): the public GBFS v3.0 feed (RIA-1116) is valid against the official
// GBFS v3.0 JSON schemas (QA Manual T9), copied unchanged into src/test/resources/gbfs/v3.0, and
// tells the truth about the network: each hub is a station, available bikes are the ones a guest
// could book now (BR12), the other docked bikes are disabled, and the free docks are the hub's
// free slots (BR10). The feed is public, so every request here is anonymous. The links at the
// public address (riaride.gbfs.public-url) are checked by GbfsControllerTest, so this class keeps
// the shared context of @IntegrationTest (RIA-1110).
@IntegrationTest
class GbfsFeedIT {

  private static final String FEED = "/api/v1/gbfs/";
  private static final String HUB = "Farol da Barra GBFS";

  @Autowired private MockMvc mvc;

  @Autowired private JdbcTemplate jdbc;

  private UUID hubId;

  // A hub with 6 slots and 5 vehicles: 1 bookable e-bike, 1 bookable e-scooter, 1 with too little
  // battery (BR12), 1 in maintenance and 1 reserved by a guest. So 2 available, 3 disabled and 1
  // free dock.
  @BeforeEach
  void hubWithBikes() {
    hubId = TestRows.touristSpot(jdbc, HUB, 6);
    TestRows.vehicle(jdbc, "GB-001", "AVAILABLE", hubId);
    var scooter = TestRows.vehicle(jdbc, "GS-002", "AVAILABLE", hubId);
    jdbc.update("update vehicle set type = 'E_SCOOTER' where id = ?", scooter);
    var lowBattery = TestRows.vehicle(jdbc, "GB-003", "AVAILABLE", hubId);
    jdbc.update("update vehicle set battery_pct = 19 where id = ?", lowBattery);
    TestRows.vehicle(jdbc, "GB-004", "MAINTENANCE", hubId);
    TestRows.vehicle(jdbc, "GB-005", "RESERVED", hubId);
  }

  @AfterEach
  void removeHub() {
    jdbc.update("delete from vehicle where hub_id = ?", hubId);
    jdbc.update("delete from hub where id = ?", hubId);
  }

  private String read(String path) throws Exception {
    return mvc.perform(get(path))
        .andExpect(status().isOk())
        .andReturn()
        .getResponse()
        .getContentAsString();
  }

  private static List<String> violations(String feed, String json) {
    return schema(feed).validate(json, InputFormat.JSON).stream().map(Error::getMessage).toList();
  }

  private static Schema schema(String feed) {
    var resource = "/gbfs/v3.0/" + feed + ".json";
    try (var schema = GbfsFeedIT.class.getResourceAsStream(resource)) {
      if (schema == null) {
        throw new IllegalStateException(resource + " is not on the test classpath");
      }
      var config = SchemaRegistryConfig.builder().formatAssertionsEnabled(true).build();
      return SchemaRegistry.withDefaultDialect(
              SpecificationVersion.DRAFT_7, registry -> registry.schemaRegistryConfig(config))
          .getSchema(schema);
    } catch (IOException unreadable) {
      throw new IllegalStateException("Could not read " + resource, unreadable);
    }
  }

  @Requirement("RIA-53")
  @ParameterizedTest(name = "{0}.json is valid against the GBFS v3.0 schema")
  @ValueSource(
      strings = {
        "gbfs",
        "system_information",
        "vehicle_types",
        "station_information",
        "station_status"
      })
  void shouldPublishAFileValidAgainstTheOfficialSchema(String feed) throws Exception {
    assertThat(violations(feed, read(FEED + feed + ".json"))).isEmpty();
  }

  // The discovery file lists every other file, and each link answers with a valid file.
  @Requirement("RIA-53")
  @Test
  void shouldLinkEveryFileFromTheDiscoveryFile() throws Exception {
    List<Map<String, String>> feeds = JsonPath.read(read(FEED + "gbfs.json"), "$.data.feeds");

    assertThat(feeds)
        .extracting(feed -> feed.get("name"))
        .containsExactlyInAnyOrder(
            "system_information", "vehicle_types", "station_information", "station_status");
    for (var feed : feeds) {
      var path = URI.create(feed.get("url")).getPath();
      assertThat(path).isEqualTo(FEED + feed.get("name") + ".json");
      assertThat(violations(feed.get("name"), read(path))).isEmpty();
    }
  }

  @Requirement("RIA-53")
  @Test
  void shouldDescribeTheHubAsAStation() throws Exception {
    var json = read(FEED + "station_information.json");
    var station = "$.data.stations[?(@.station_id == '" + hubId + "')]";

    // A name in each language system_information declares, as GBFS v3.0 requires.
    assertThat(JsonPath.<List<String>>read(json, station + ".name[*].language"))
        .containsExactly("pt", "en");
    assertThat(JsonPath.<List<String>>read(json, station + ".name[*].text"))
        .containsExactly(HUB, HUB);
    assertThat(JsonPath.<List<Integer>>read(json, station + ".capacity")).containsExactly(6);
  }

  // BR12: only a bike a guest could book now is available, so a reserved one is disabled too; BR10:
  // the free docks are free slots.
  @Requirement("RIA-53")
  @Test
  void shouldCountOnlyBookableBikesAsAvailable() throws Exception {
    var json = read(FEED + "station_status.json");
    var station = "$.data.stations[?(@.station_id == '" + hubId + "')]";

    assertThat(JsonPath.<List<Integer>>read(json, station + ".num_vehicles_available"))
        .containsExactly(2);
    assertThat(
            JsonPath.<List<Integer>>read(
                json, station + ".vehicle_types_available[?(@.vehicle_type_id == 'e_bike')].count"))
        .containsExactly(1);
    assertThat(
            JsonPath.<List<Integer>>read(
                json,
                station + ".vehicle_types_available[?(@.vehicle_type_id == 'e_scooter')].count"))
        .containsExactly(1);
    assertThat(JsonPath.<List<Integer>>read(json, station + ".num_vehicles_disabled"))
        .containsExactly(3);
    assertThat(JsonPath.<List<Integer>>read(json, station + ".num_docks_available"))
        .containsExactly(1);
    assertThat(JsonPath.<List<Boolean>>read(json, station + ".is_returning")).containsExactly(true);
  }

  // BR10: a full hub takes no bike back until a slot frees.
  @Requirement("RIA-53")
  @Test
  void shouldNotTakeBikesBackAtAFullHub() throws Exception {
    TestRows.vehicle(jdbc, "GB-006", "AVAILABLE", hubId);

    var json = read(FEED + "station_status.json");
    var station = "$.data.stations[?(@.station_id == '" + hubId + "')]";

    assertThat(JsonPath.<List<Integer>>read(json, station + ".num_docks_available"))
        .containsExactly(0);
    assertThat(JsonPath.<List<Boolean>>read(json, station + ".is_returning"))
        .containsExactly(false);
  }

  @Requirement("RIA-53")
  @Test
  void shouldPublishAnEmptyHubWithAllDocksFreeAndExpectedMetadata() throws Exception {
    var emptyHubId = TestRows.touristSpot(jdbc, "Salinas Empty GBFS", 4);
    try {
      var informationJson = read(FEED + "station_information.json");
      var statusJson = read(FEED + "station_status.json");

      assertThat(violations("station_information", informationJson)).isEmpty();
      assertThat(violations("station_status", statusJson)).isEmpty();
      assertThat(JsonPath.<Integer>read(informationJson, "$.ttl")).isEqualTo(60);
      assertThat(JsonPath.<String>read(informationJson, "$.last_updated"))
          .matches("^\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}Z$");
      assertThat(JsonPath.<Integer>read(statusJson, "$.ttl")).isZero();
      assertThat(JsonPath.<String>read(statusJson, "$.last_updated"))
          .matches("^\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}Z$");

      var station = "$.data.stations[?(@.station_id == '" + emptyHubId + "')]";
      assertThat(JsonPath.<List<Integer>>read(statusJson, station + ".num_vehicles_available"))
          .containsExactly(0);
      assertThat(JsonPath.<List<Integer>>read(statusJson, station + ".num_vehicles_disabled"))
          .containsExactly(0);
      assertThat(JsonPath.<List<Integer>>read(statusJson, station + ".num_docks_available"))
          .containsExactly(4);
      assertThat(JsonPath.<List<Boolean>>read(statusJson, station + ".is_returning"))
          .containsExactly(true);
    } finally {
      jdbc.update("delete from hub where id = ?", emptyHubId);
    }
  }

  @Requirement("RIA-53")
  @Test
  void shouldOmitDeletedHubAndPublishValidMetadata() throws Exception {
    jdbc.update("delete from vehicle where hub_id = ?", hubId);
    jdbc.update("delete from hub where id = ?", hubId);

    var informationJson = read(FEED + "station_information.json");
    var statusJson = read(FEED + "station_status.json");

    assertThat(violations("station_information", informationJson)).isEmpty();
    assertThat(violations("station_status", statusJson)).isEmpty();
    var station = "$.data.stations[?(@.station_id == '" + hubId + "')]";
    assertThat(JsonPath.<List<?>>read(informationJson, station)).isEmpty();
    assertThat(JsonPath.<List<?>>read(statusJson, station)).isEmpty();
    assertThat(JsonPath.<Integer>read(informationJson, "$.ttl")).isEqualTo(60);
    assertThat(JsonPath.<String>read(informationJson, "$.last_updated"))
        .matches("^\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}Z$");
    assertThat(JsonPath.<Integer>read(statusJson, "$.ttl")).isZero();
    assertThat(JsonPath.<String>read(statusJson, "$.last_updated"))
        .matches("^\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}Z$");
  }
}
