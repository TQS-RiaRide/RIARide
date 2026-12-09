package com.riaride.telemetry.internal.mqtt;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.riaride.MqttContracts;
import com.riaride.telemetry.internal.application.FaultCode;
import java.time.Instant;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.json.JsonMapper;

// Unit and contract test (Surefire): a fault event (topic riaride/vehicles/{code}/events, payload
// as in contracts/mqtt/fault-event.schema.json) becomes a FaultReport. Every payload is checked
// against the JSON Schema too, so the mapper and the contract cannot drift apart (RIA-97).
class FaultMessageMapperTest {

  private static final String TOPIC = "riaride/vehicles/EB-601/events";
  private static final String MESSAGE_ID = "7b1e5c3a-2d4f-4a6b-8c9d-1e2f3a4b5c6d";

  private final FaultMessageMapper mapper = new FaultMessageMapper(JsonMapper.builder().build());

  private static String fault(String faultCode, String description) {
    return """
    {"messageId": "%s", "emittedAt": "2026-12-06T09:30:00Z",
     "faultCode": %s, "description": %s}
    """
        .formatted(MESSAGE_ID, faultCode, description);
  }

  @Requirement("RIA-97")
  @ParameterizedTest
  @EnumSource(FaultCode.class)
  void shouldMapEveryFaultCodeTheSchemaAllows(FaultCode code) {
    var payload = fault("\"" + code.name() + "\"", "\"Reported by the bike\"");

    var report = mapper.map(TOPIC, TelemetryMessageMapperTest.payload(payload));

    assertThat(MqttContracts.faultEventViolations(payload)).isEmpty();
    assertThat(report.vehicleCode()).isEqualTo("EB-601");
    assertThat(report.faultCode()).isEqualTo(code);
    assertThat(report.messageId()).isEqualTo(UUID.fromString(MESSAGE_ID));
    assertThat(report.emittedAt()).isEqualTo(Instant.parse("2026-12-06T09:30:00Z"));
    assertThat(report.description()).isEqualTo("Reported by the bike");
  }

  @Requirement("RIA-97")
  @Test
  void shouldAcceptAWhitespaceOnlyDescriptionBecauseTheSchemaDoes() {
    var payload = fault("\"LOCK\"", "\"  \"");

    var report = mapper.map(TOPIC, TelemetryMessageMapperTest.payload(payload));

    assertThat(MqttContracts.faultEventViolations(payload)).isEmpty();
    assertThat(report.description()).isEqualTo("  ");
  }

  @Requirement("RIA-97")
  @ParameterizedTest
  @MethodSource("payloadsTheSchemaRejects")
  void shouldRejectPayloadTheSchemaRejects(String payload) {
    assertThat(MqttContracts.faultEventViolations(payload)).isNotEmpty();

    assertThatThrownBy(() -> mapper.map(TOPIC, TelemetryMessageMapperTest.payload(payload)))
        .isInstanceOf(InvalidTelemetryMessageException.class);
  }

  static Stream<String> payloadsTheSchemaRejects() {
    return Stream.of(
        """
        {"messageId": "7b1e5c3a-2d4f-4a6b-8c9d-1e2f3a4b5c6d", "emittedAt": "2026-12-06T09:30:00Z",
         "faultCode": "ENGINE", "description": "x"}
        """,
        """
        {"messageId": "abc", "emittedAt": "2026-12-06T09:30:00Z",
         "faultCode": "BRAKES", "description": "x"}
        """,
        """
        {"messageId": "7b1e5c3a-2d4f-4a6b-8c9d-1e2f3a4b5c6d", "emittedAt": "2026-12-06T09:30:00Z",
         "faultCode": "BRAKES", "description": ""}
        """,
        """
        {"messageId": "7b1e5c3a-2d4f-4a6b-8c9d-1e2f3a4b5c6d", "emittedAt": "2026-12-06T09:30:00Z",
         "faultCode": "BRAKES"}
        """,
        """
        {"messageId": "7b1e5c3a-2d4f-4a6b-8c9d-1e2f3a4b5c6d",
         "faultCode": "BRAKES", "description": "x"}
        """,
        """
        {"messageId": "7b1e5c3a-2d4f-4a6b-8c9d-1e2f3a4b5c6d", "emittedAt": "yesterday",
         "faultCode": "BRAKES", "description": "x"}
        """,
        """
        {"messageId": "1-1-1-1-1", "emittedAt": "2026-12-06T09:30:00Z",
         "faultCode": "BRAKES", "description": "x"}
        """);
  }

  @Requirement("RIA-97")
  @ParameterizedTest
  @ValueSource(
      strings = {
        "riaride/vehicles/EB-1/telemetry",
        "riaride/vehicles/a b/events",
        "riaride/vehicles//events"
      })
  void shouldRejectOtherTopics(String topic) {
    var payload = fault("\"BRAKES\"", "\"x\"");

    assertThatThrownBy(() -> mapper.map(topic, TelemetryMessageMapperTest.payload(payload)))
        .isInstanceOf(InvalidTelemetryMessageException.class);
  }

  @Requirement("RIA-97")
  @Test
  void shouldRejectNonJson() {
    assertThatThrownBy(() -> mapper.map(TOPIC, TelemetryMessageMapperTest.payload("not json")))
        .isInstanceOf(InvalidTelemetryMessageException.class);
  }
}
