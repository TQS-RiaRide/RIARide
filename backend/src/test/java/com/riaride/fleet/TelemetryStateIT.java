package com.riaride.fleet;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.riaride.FixedClockConfiguration;
import com.riaride.TestMosquitto;
import com.riaride.TestcontainersConfiguration;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

// Integration test (Failsafe): a telemetry reading published to Mosquitto (in Testcontainers), as
// the simulator does, goes through the MQTT adapter and the fleet listener and is stored on the
// bike within 5 s (RIA-58). A reading for a second bike, published last, marks the point by which
// the earlier messages were processed: no sleeps (see UnusableTelemetryIT).
@SpringBootTest
@Import({TestcontainersConfiguration.class, FixedClockConfiguration.class})
class TelemetryStateIT {

  private static final UUID HUB = UUID.fromString("00000000-0000-0000-0000-00000000b158");
  private static final Duration TELEMETRY_LAG = Duration.ofSeconds(5);
  private static final Instant NOW = FixedClockConfiguration.NOW;

  @Autowired private JdbcTemplate jdbc;

  @DynamicPropertySource
  static void mqtt(DynamicPropertyRegistry registry) {
    TestMosquitto.registerProperties(registry);
  }

  // EB-581 is the bike under test; EB-582 is the marker bike. Neither has telemetry yet.
  @BeforeEach
  void twoBikesAtAHub() {
    removeBikesAndHub();
    jdbc.update(
        """
        insert into hub (id, name, kind, hotel_id, latitude, longitude, capacity)
        values (?, 'Cais dos Botes', 'TOURIST_SPOT', null, 40.64, -8.66, 6)
        """,
        HUB);
    for (var code : new String[] {"EB-581", "EB-582"}) {
      jdbc.update(
          """
          insert into vehicle (id, code, type, status, hub_id, battery_pct)
          values (?, ?, 'E_BIKE', 'AVAILABLE', ?, 80)
          """,
          UUID.randomUUID(),
          code,
          HUB);
    }
  }

  @AfterEach
  void removeBikesAndHub() {
    jdbc.update("delete from vehicle where hub_id = ?", HUB);
    jdbc.update("delete from hub where id = ?", HUB);
  }

  @Requirement("RIA-58")
  @Test
  void shouldStoreTheReadingWithin5Seconds() {
    TestMosquitto.publishTelemetry(
        "EB-581",
        UUID.randomUUID(),
        64,
        HUB.toString(),
        "LOCKED",
        NOW.plusSeconds(5),
        40.65,
        -8.66);

    await().atMost(TELEMETRY_LAG).until(() -> stored("EB-581").get("battery_pct").equals(64));
    var stored = stored("EB-581");
    assertThat(stored.get("lock_state")).isEqualTo("LOCKED");
    assertThat(stored.get("reported_hub_id")).isEqualTo(HUB);
    assertThat(stored.get("latitude")).isEqualTo(40.65);
    assertThat(stored.get("longitude")).isEqualTo(-8.66);
    assertThat(stored.get("status")).isEqualTo("AVAILABLE");
  }

  // QoS 1 may deliver a message twice; here the copy carries other values, so applying it twice
  // would show.
  @Requirement("RIA-58")
  @Test
  void shouldIgnoreARedeliveredMessage() {
    var messageId = UUID.randomUUID();
    TestMosquitto.publishTelemetry(
        "EB-581", messageId, 64, HUB.toString(), "LOCKED", NOW.plusSeconds(5), 40.65, -8.66);
    TestMosquitto.publishTelemetry(
        "EB-581", messageId, 30, null, "UNLOCKED", NOW.plusSeconds(6), 40.66, -8.67);
    TestMosquitto.publishTelemetry("EB-582", 42, HUB.toString());

    await().atMost(TELEMETRY_LAG).until(() -> stored("EB-582").get("battery_pct").equals(42));
    var stored = stored("EB-581");
    assertThat(stored.get("battery_pct")).isEqualTo(64);
    assertThat(stored.get("lock_state")).isEqualTo("LOCKED");
  }

  private Map<String, Object> stored(String code) {
    return jdbc.queryForMap(
        """
        select battery_pct, lock_state, reported_hub_id, latitude, longitude, status
        from vehicle where code = ?
        """,
        code);
  }
}
