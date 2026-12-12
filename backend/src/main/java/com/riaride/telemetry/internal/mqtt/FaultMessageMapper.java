package com.riaride.telemetry.internal.mqtt;

import com.riaride.telemetry.internal.application.FaultCode;
import com.riaride.telemetry.internal.application.FaultReport;
import java.time.Instant;
import java.util.UUID;
import java.util.regex.Pattern;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

// Turns a simulator fault event into a FaultReport for the telemetry port (RIA-97). The vehicle
// code is only in the topic (riaride/vehicles/{code}/events); the payload follows
// contracts/mqtt/fault-event.schema.json, which the mapper's tests check it against. Properties the
// schema does not know are ignored.
class FaultMessageMapper {

  private static final Pattern TOPIC =
      Pattern.compile("riaride/vehicles/([A-Za-z0-9-]{1,32})/events");

  private final JsonMapper json;

  FaultMessageMapper(JsonMapper json) {
    this.json = json;
  }

  FaultReport map(String topic, byte[] payload) {
    var match = MessageFields.topic(TOPIC, topic, "Not a vehicle events topic.");
    var event = readTree(payload);
    return new FaultReport(
        match.group(1),
        messageId(event),
        instant(requiredText(event, "emittedAt")),
        faultCode(event),
        description(event));
  }

  private JsonNode readTree(byte[] payload) {
    return MessageFields.readTree(json, payload);
  }

  private static String requiredText(JsonNode event, String field) {
    return MessageFields.requiredText(event, field);
  }

  private static UUID messageId(JsonNode event) {
    var text = requiredText(event, "messageId");
    try {
      var id = UUID.fromString(text);
      // UUID.fromString also accepts short forms such as 1-1-1-1-1, which the schema rejects.
      if (!id.toString().equalsIgnoreCase(text)) {
        throw new IllegalArgumentException("Not in the canonical UUID form");
      }
      return id;
    } catch (IllegalArgumentException notAUuid) {
      throw new InvalidTelemetryMessageException("Missing or invalid field messageId.");
    }
  }

  private static Instant instant(String value) {
    return MessageFields.instant(value);
  }

  private static FaultCode faultCode(JsonNode event) {
    try {
      return FaultCode.valueOf(requiredText(event, "faultCode"));
    } catch (IllegalArgumentException notAFaultCode) {
      throw new InvalidTelemetryMessageException("Missing or invalid field faultCode.");
    }
  }

  // The schema asks for a string of at least one character; the domain handles blank text.
  private static String description(JsonNode event) {
    var description = requiredText(event, "description");
    if (description.isEmpty()) {
      throw new InvalidTelemetryMessageException("Missing or invalid field description.");
    }
    return description;
  }
}
