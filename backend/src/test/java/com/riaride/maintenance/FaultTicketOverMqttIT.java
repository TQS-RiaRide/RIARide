package com.riaride.maintenance;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.riaride.FixedClockConfiguration;
import com.riaride.TestMosquitto;
import com.riaride.TestRows;
import com.riaride.TestcontainersConfiguration;
import java.time.Duration;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

// Integration test (Failsafe): a fault reported over MQTT opens one ticket (RIA-97), with the real
// MQTT adapter, PostgreSQL and Mosquitto in Testcontainers and nothing replaced. The adapter hands
// messages over one at a time, in order, so a telemetry reading published after the faults works
// as a probe: once its battery shows, the faults before it have been handled.
@SpringBootTest(properties = "logging.level.com.riaride.telemetry=DEBUG")
@Import({TestcontainersConfiguration.class, FixedClockConfiguration.class})
@ExtendWith(OutputCaptureExtension.class)
class FaultTicketOverMqttIT {

  private static final Duration MQTT_DELIVERY = Duration.ofSeconds(20);
  private static final String BIKE = "EB-972";
  private static final String UNKNOWN_BIKE = "EB-NOT-REGISTERED";
  private static final int PROBE_BATTERY = 79;

  @Autowired private JdbcTemplate jdbc;

  private UUID hub;

  @DynamicPropertySource
  static void mqtt(DynamicPropertyRegistry registry) {
    TestMosquitto.registerProperties(registry);
  }

  @BeforeEach
  void anAvailableBike() {
    hub = TestRows.touristSpot(jdbc, "Praia da Barra", 4);
    TestRows.vehicle(jdbc, BIKE, "AVAILABLE", hub);
  }

  @AfterEach
  void cleanUp() {
    jdbc.update(
        "delete from maintenance_ticket where vehicle_id"
            + " in (select id from vehicle where code = ?)",
        BIKE);
    jdbc.update("delete from vehicle where code = ?", BIKE);
    jdbc.update("delete from hub where id = ?", hub);
  }

  @Requirement("RIA-97")
  @Test
  void shouldOpenExactlyOneTicketWhenSameFaultArrivesTwice() {
    var messageId = UUID.randomUUID().toString();

    TestMosquitto.publishFault(BIKE, messageId, "BRAKES");
    TestMosquitto.publishFault(BIKE, messageId, "BRAKES");
    awaitProbe();

    assertThat(
            jdbc.queryForObject(
                "select count(*) from maintenance_ticket where fault_message_id = ?::uuid",
                Integer.class,
                messageId))
        .isEqualTo(1);
    assertThat(jdbc.queryForObject("select status from vehicle where code = ?", String.class, BIKE))
        .isEqualTo("MAINTENANCE");
  }

  @Requirement("RIA-97")
  @Test
  void shouldDropFaultForUnknownBikeWithoutRollingBack(CapturedOutput output) {
    var messageId = UUID.randomUUID().toString();

    TestMosquitto.publishFault(UNKNOWN_BIKE, messageId, "BRAKES");
    awaitProbe();

    assertThat(
            jdbc.queryForObject(
                "select count(*) from maintenance_ticket where fault_message_id = ?::uuid",
                Integer.class,
                messageId))
        .isZero();
    assertThat(output.getAll())
        .contains("ignored: the vehicle is unknown or retired")
        .doesNotContain("UnexpectedRollbackException")
        .doesNotContain("dropped");
  }

  private void awaitProbe() {
    TestMosquitto.publishTelemetry(BIKE, PROBE_BATTERY, null);
    await()
        .atMost(MQTT_DELIVERY)
        .untilAsserted(() ->
            assertThat(
                    jdbc.queryForObject(
                        "select battery_pct from vehicle where code = ?", Integer.class, BIKE))
                .isEqualTo(PROBE_BATTERY));
  }
}
