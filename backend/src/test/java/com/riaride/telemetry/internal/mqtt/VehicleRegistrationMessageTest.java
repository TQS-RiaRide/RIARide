package com.riaride.telemetry.internal.mqtt;

import static org.assertj.core.api.Assertions.assertThat;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.riaride.MqttContracts;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.json.JsonMapper;

// Unit test (Surefire): the registration message follows
// contracts/mqtt/vehicle-registration.schema.json (RIA-1143).
class VehicleRegistrationMessageTest {

  private static final Instant NOW = Instant.parse("2026-12-11T10:00:00.123456789Z");

  private final JsonMapper json = JsonMapper.builder().build();

  @Requirement("RIA-57")
  @ParameterizedTest
  @NullSource
  @ValueSource(strings = "ded64655-0ca3-5c5c-9dd8-c641407a63c5")
  void shouldFollowTheContract(String hubId) {
    var message = VehicleRegistrationMessage.of("EB-401", hubId, 40.6443, -8.6455, NOW);

    var payload = new String(message.payload(json), StandardCharsets.UTF_8);

    assertThat(MqttContracts.registrationViolations(payload)).isEmpty();
    var body = json.readTree(payload);
    assertThat(body.get("hubId").isNull()).isEqualTo(hubId == null);
    assertThat(body.get("position").get("lat").asDouble()).isEqualTo(40.6443);
    assertThat(body.get("position").get("lon").asDouble()).isEqualTo(-8.6455);
    assertThat(body.get("emittedAt").asString()).isEqualTo("2026-12-11T10:00:00.123Z");
  }

  @Requirement("RIA-57")
  @Test
  void shouldBePublishedOnTheVehiclesRegistrationTopic() {
    var message = VehicleRegistrationMessage.of("EB-401", null, 40.6443, -8.6455, NOW);

    assertThat(message.topic()).isEqualTo("riaride/vehicles/EB-401/registration");
  }
}
