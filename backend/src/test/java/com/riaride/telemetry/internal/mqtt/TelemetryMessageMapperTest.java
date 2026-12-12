package com.riaride.telemetry.internal.mqtt;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.riaride.MqttContracts;
import com.riaride.telemetry.internal.application.LockState;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.json.JsonMapper;

// Unit test (Surefire): a telemetry message (topic riaride/vehicles/{code}/telemetry, payload as in
// contracts/mqtt/telemetry.schema.json) becomes a TelemetryReading for the telemetry port.
class TelemetryMessageMapperTest {

  private final TelemetryMessageMapper mapper =
      new TelemetryMessageMapper(JsonMapper.builder().build());

  static byte[] payload(String json) {
    return json.getBytes(StandardCharsets.UTF_8);
  }

  static final String DOCKED_READING =
      """
      {"messageId": "3f6c1d2e-7a4b-4c1d-9e2f-0a1b2c3d4e5f", "emittedAt": "2026-11-30T10:00:05.123Z",
       "batteryPct": 18, "lockState": "LOCKED", "hubId": "ded64655-0ca3-5c5c-9dd8-c641407a63c5",
       "position": {"lat": 40.6405, "lon": -8.6538}}
      """;

  @Requirement("RIA-59")
  @Test
  void shouldTakeTheVehicleCodeFromTheTopicAndTheReadingFromThePayload() {
    var event = mapper.map("riaride/vehicles/EB-601/telemetry", payload(DOCKED_READING));

    assertThat(event.vehicleCode()).isEqualTo("EB-601");
    assertThat(event.messageId()).isEqualTo("3f6c1d2e-7a4b-4c1d-9e2f-0a1b2c3d4e5f");
    assertThat(event.emittedAt()).isEqualTo(Instant.parse("2026-11-30T10:00:05.123Z"));
    assertThat(event.batteryPct()).isEqualTo(18);
    assertThat(event.lockState()).isEqualTo(LockState.LOCKED);
    assertThat(event.hubId()).isEqualTo("ded64655-0ca3-5c5c-9dd8-c641407a63c5");
  }

  @Requirement("RIA-59")
  @Test
  void shouldKeepANullHubWhileTheVehicleIsRidden() {
    var riding = DOCKED_READING.replace("\"ded64655-0ca3-5c5c-9dd8-c641407a63c5\"", "null");

    var event = mapper.map("riaride/vehicles/EB-601/telemetry", payload(riding));

    assertThat(event.hubId()).isNull();
  }

  @Requirement("RIA-59")
  @ParameterizedTest
  @ValueSource(
      strings = {
        "riaride/vehicles/EB-601/events",
        "riaride/vehicles//telemetry",
        "other/EB-601/telemetry",
        "riaride/vehicles/EB 601\n/telemetry",
        "riaride/vehicles/EB-6012345678901234567890123456789012/telemetry"
      })
  // The code is a topic segment anyone on the broker can choose, so it is checked before it is used
  // or logged: letters, digits and hyphens, at most 32 characters (the vehicle.code column).
  void shouldRejectATopicThatIsNotAVehicleTelemetryTopic(String topic) {
    assertThatThrownBy(() -> mapper.map(topic, payload(DOCKED_READING)))
        .isInstanceOf(InvalidTelemetryMessageException.class);
  }

  @Requirement("RIA-59")
  @ParameterizedTest
  @ValueSource(
      strings = {
        "not json",
        "{}",
        "{\"messageId\": \"m1\", \"emittedAt\": \"2026-11-30T10:00:05Z\", \"lockState\": "
            + "\"LOCKED\"}",
        "{\"messageId\": \"m1\", \"emittedAt\": \"yesterday\", \"batteryPct\": 50, \"lockState\": "
            + "\"LOCKED\"}",
        "{\"messageId\": \"m1\", \"emittedAt\": \"2026-11-30T10:00:05Z\", \"batteryPct\": "
            + "\"high\", \"lockState\": \"LOCKED\"}"
      })
  void shouldRejectAPayloadThatIsNotAValidReading(String json) {
    assertThatThrownBy(() -> mapper.map("riaride/vehicles/EB-601/telemetry", payload(json)))
        .isInstanceOf(InvalidTelemetryMessageException.class);
  }

  @Requirement("RIA-59")
  @ParameterizedTest
  @ValueSource(ints = {-1, 101})
  void shouldRejectABatteryOutside0To100Percent(int percent) {
    var reading = DOCKED_READING.replace("\"batteryPct\": 18", "\"batteryPct\": " + percent);

    assertThatThrownBy(() -> mapper.map("riaride/vehicles/EB-601/telemetry", payload(reading)))
        .isInstanceOf(InvalidTelemetryMessageException.class);
  }

  // The backend half of the contract test (RIA-58): the reading these tests map is one the
  // simulator may publish, so a change to the schema that breaks the adapter fails here.
  @Requirement("RIA-58")
  @Test
  void shouldFollowTheTelemetryContract() {
    assertThat(MqttContracts.telemetryViolations(DOCKED_READING)).isEmpty();
  }

  @Requirement("RIA-58")
  @Test
  void shouldReadThePosition() {
    var event = mapper.map("riaride/vehicles/EB-601/telemetry", payload(DOCKED_READING));

    assertThat(event.latitude()).isEqualTo(40.6405);
    assertThat(event.longitude()).isEqualTo(-8.6538);
  }

  @Requirement("RIA-58")
  @ParameterizedTest
  @CsvSource({"90, 180", "-90, -180"})
  void shouldAcceptAPositionAtTheLimits(double lat, double lon) {
    var reading =
        DOCKED_READING.replace(
            "{\"lat\": 40.6405, \"lon\": -8.6538}", "{\"lat\": " + lat + ", \"lon\": " + lon + "}");

    var event = mapper.map("riaride/vehicles/EB-601/telemetry", payload(reading));

    assertThat(event.latitude()).isEqualTo(lat);
    assertThat(event.longitude()).isEqualTo(lon);
  }

  // Each breaks one field the fleet stores (RIA-58). Dropped here, it cannot reach the database,
  // fail there, roll back and be redelivered forever (QoS 1). The hub and message ids are UUIDs on
  // the platform, a stricter rule than the schema's for hubId.
  static Stream<String> readingsTheFleetCannotStore() {
    return Stream.of(
        DOCKED_READING.replace("\"position\"", "\"place\""),
        DOCKED_READING.replace(
            "\"position\": {\"lat\": 40.6405, \"lon\": -8.6538}", "\"position\": null"),
        DOCKED_READING.replace("\"lat\": 40.6405", "\"lat\": 90.0001"),
        DOCKED_READING.replace("\"lon\": -8.6538", "\"lon\": -180.0001"),
        DOCKED_READING.replace("\"lat\": 40.6405", "\"lat\": \"40.6405\""),
        DOCKED_READING.replace(", \"lon\": -8.6538", ""),
        DOCKED_READING.replace("\"ded64655-0ca3-5c5c-9dd8-c641407a63c5\"", "\"Marés Centro\""),
        DOCKED_READING.replace("\"3f6c1d2e-7a4b-4c1d-9e2f-0a1b2c3d4e5f\"", "\"m1\""),
        DOCKED_READING.replace("\"LOCKED\"", "\"OPEN\""));
  }

  @Requirement("RIA-58")
  @ParameterizedTest
  @MethodSource("readingsTheFleetCannotStore")
  void shouldRejectAReadingTheFleetCannotStore(String json) {
    assertThatThrownBy(() -> mapper.map("riaride/vehicles/EB-601/telemetry", payload(json)))
        .isInstanceOf(InvalidTelemetryMessageException.class);
  }

  // Only the schema's enum values reach the port; anything else is not a valid reading.
  @Requirement("RIA-59")
  @ParameterizedTest
  @ValueSource(strings = {"unlocked", "PARKED", ""})
  void shouldRejectALockStateOutsideTheContract(String lockState) {
    var reading = DOCKED_READING.replace("\"LOCKED\"", "\"" + lockState + "\"");

    assertThatThrownBy(() -> mapper.map("riaride/vehicles/EB-601/telemetry", payload(reading)))
        .isInstanceOf(InvalidTelemetryMessageException.class)
        .hasMessage("Missing or invalid field lockState.");
  }
}
