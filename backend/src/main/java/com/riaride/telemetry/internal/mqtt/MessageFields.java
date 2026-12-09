package com.riaride.telemetry.internal.mqtt;

import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.regex.MatchResult;
import java.util.regex.Pattern;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

// Helpers shared by the MQTT message mappers (RIA-59 telemetry, RIA-97 fault events): matching the
// topic, reading the JSON tree and picking typed fields. Each failure is an
// InvalidTelemetryMessageException, which the handler logs and drops.
final class MessageFields {

  private MessageFields() {}

  // The match of the topic against the pattern, whose group 1 is the vehicle code.
  static MatchResult topic(Pattern pattern, String topic, String notMatchingMessage) {
    var match = pattern.matcher(topic == null ? "" : topic);
    if (!match.matches()) {
      throw new InvalidTelemetryMessageException(notMatchingMessage);
    }
    return match;
  }

  static JsonNode readTree(JsonMapper json, byte[] payload) {
    try {
      return json.readTree(payload);
    } catch (JacksonException notJson) {
      throw new InvalidTelemetryMessageException("The payload is not JSON.", notJson);
    }
  }

  static String requiredText(JsonNode message, String field) {
    var node = message.get(field);
    if (node == null || !node.isString()) {
      throw new InvalidTelemetryMessageException("Missing or invalid field " + field + ".");
    }
    return node.asString();
  }

  static String optionalText(JsonNode message, String field) {
    var node = message.get(field);
    return node == null || node.isNull() ? null : node.asString();
  }

  static Instant instant(String value) {
    try {
      return Instant.parse(value);
    } catch (DateTimeParseException notATimestamp) {
      throw new InvalidTelemetryMessageException("Invalid field emittedAt.", notATimestamp);
    }
  }
}
