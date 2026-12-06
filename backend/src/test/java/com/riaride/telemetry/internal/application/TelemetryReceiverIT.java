package com.riaride.telemetry.internal.application;

import static org.assertj.core.api.Assertions.assertThat;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.riaride.FixedClockConfiguration;
import com.riaride.TestcontainersConfiguration;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

// Integration test (Failsafe, PostgreSQL in Testcontainers, MQTT turned off): stands in for a
// replacement simulator's adapter. It reaches the platform only through TelemetryReceiver, with no
// broker and no MQTT adapter running, and the business logic behind the port works unchanged
// (guidelines 4.4).
@SpringBootTest
@Import({TestcontainersConfiguration.class, FixedClockConfiguration.class})
class TelemetryReceiverIT {

  private static final UUID HUB = UUID.fromString("00000000-0000-0000-0000-00000000b161");
  private static final String BIKE = "EB-861";
  private static final Instant NOW = FixedClockConfiguration.NOW;

  @Autowired private TelemetryReceiver receiver;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private ApplicationContext context;

  // EB-861 last reported 80 % at NOW.
  @BeforeEach
  void aBikeAtAHub() {
    removeBikeAndHub();
    jdbc.update(
        """
        insert into hub (id, name, kind, hotel_id, latitude, longitude, capacity)
        values (?, 'Cais dos Moliceiros', 'TOURIST_SPOT', null, 40.64, -8.65, 6)
        """,
        HUB);
    jdbc.update(
        """
        insert into vehicle (id, code, type, status, hub_id, battery_pct, last_telemetry_at)
        values (?, ?, 'E_BIKE', 'AVAILABLE', ?, 80, ?)
        """,
        UUID.randomUUID(),
        BIKE,
        HUB,
        Timestamp.from(NOW));
  }

  @AfterEach
  void removeBikeAndHub() {
    jdbc.update("delete from vehicle where hub_id = ?", HUB);
    jdbc.update("delete from hub where id = ?", HUB);
  }

  @Requirement("RIA-59")
  @Test
  void shouldUpdateTheBatteryWhenAReadingArrivesThroughThePortWithoutMqtt() {
    receiver.receive(
        new TelemetryReading(
            BIKE,
            UUID.randomUUID().toString(),
            NOW.plusSeconds(5),
            64,
            HUB.toString(),
            LockState.LOCKED,
            40.6405,
            -8.6538));

    assertThat(
            jdbc.queryForObject(
                "select battery_pct from vehicle where code = ?", Integer.class, BIKE))
        .isEqualTo(64);
  }

  // With MQTT turned off (the test default) no MQTT adapter runs, yet the port is there for any
  // other adapter to call: neither the telemetry subscriber nor the command publisher starts. Both
  // are package-private, so they are looked up by name.
  @Requirement("RIA-59")
  @Test
  void shouldOfferThePortWithoutStartingTheMqttAdapterWhenMqttIsTurnedOff()
      throws ClassNotFoundException {
    var mqttCommandPublisher =
        Class.forName("com.riaride.telemetry.internal.mqtt.MqttVehicleCommandPublisher");
    var mqttSubscriber =
        Class.forName("com.riaride.telemetry.internal.mqtt.MqttTelemetrySubscriber");

    assertThat(context.getBeanNamesForType(TelemetryReceiver.class)).hasSize(1);
    assertThat(context.getBeanNamesForType(mqttCommandPublisher)).isEmpty();
    assertThat(context.getBeanNamesForType(mqttSubscriber)).isEmpty();
  }
}
