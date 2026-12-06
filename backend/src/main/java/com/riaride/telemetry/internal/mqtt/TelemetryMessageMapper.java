package com.riaride.telemetry.internal.mqtt;

import com.riaride.telemetry.internal.application.LockState;
import com.riaride.telemetry.internal.application.TelemetryReading;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.regex.Pattern;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

// Turns a simulator telemetry message into a TelemetryReading for the telemetry port. The vehicle
// code is only in the topic (riaride/vehicles/{code}/telemetry); the payload follows
// contracts/mqtt/telemetry.schema.json. This is the only class that knows the simulator's format.
// Every field the fleet stores is checked, so a reading the database would refuse is dropped here
// instead of being redelivered forever (QoS 1). The hub and message ids must be UUIDs, the
// platform's ids, which is stricter than the schema for hubId. TelemetryMessageMapperTest checks
// its fixture against the schema (the backend half of the contract test, RIA-58).
class TelemetryMessageMapper {

  private static final Pattern TOPIC =
      Pattern.compile("riaride/vehicles/([A-Za-z0-9-]{1,32})/telemetry");
  private static final int MIN_BATTERY = 0;
  private static final int MAX_BATTERY = 100;
  // The canonical text of a UUID, in either case (the schema's uuid format). UUID.fromString alone
  // also takes short forms such as 1-1-1-1-1.
  private static final Pattern UUID_TEXT =
      Pattern.compile(
          "\\p{XDigit}{8}-\\p{XDigit}{4}-\\p{XDigit}{4}-\\p{XDigit}{4}-\\p{XDigit}{12}");
  private static final double MAX_LATITUDE = 90;
  private static final double MAX_LONGITUDE = 180;

  private final JsonMapper json;

  TelemetryMessageMapper(JsonMapper json) {
    this.json = json;
  }

  TelemetryReading map(String topic, byte[] payload) {
    var match = TOPIC.matcher(topic == null ? "" : topic);
    if (!match.matches()) {
      throw new InvalidTelemetryMessageException("Not a vehicle telemetry topic.");
    }
    var reading = readTree(payload);
    var position = reading.get("position");
    if (position == null || !position.isObject()) {
      throw new InvalidTelemetryMessageException("Missing or invalid field position.");
    }
    return new TelemetryReading(
        match.group(1),
        uuid(requiredText(reading, "messageId"), "messageId"),
        instant(requiredText(reading, "emittedAt")),
        battery(reading),
        hubId(reading),
        lockState(reading),
        degrees(position, "lat", MAX_LATITUDE),
        degrees(position, "lon", MAX_LONGITUDE));
  }

  private JsonNode readTree(byte[] payload) {
    try {
      return json.readTree(payload);
    } catch (JacksonException notJson) {
      throw new InvalidTelemetryMessageException("The payload is not JSON.", notJson);
    }
  }

  private static String requiredText(JsonNode reading, String field) {
    var node = reading.get(field);
    if (node == null || !node.isString()) {
      throw new InvalidTelemetryMessageException("Missing or invalid field " + field + ".");
    }
    return node.asString();
  }

  private static String hubId(JsonNode reading) {
    var node = reading.get("hubId");
    if (node == null || node.isNull()) {
      return null;
    }
    if (!node.isString()) {
      throw new InvalidTelemetryMessageException("Invalid field hubId.");
    }
    return uuid(node.asString(), "hubId");
  }

  private static String uuid(String value, String field) {
    if (!UUID_TEXT.matcher(value).matches()) {
      throw new InvalidTelemetryMessageException("Invalid field " + field + ".");
    }
    return value;
  }

  private static double degrees(JsonNode position, String field, double max) {
    var node = position.get(field);
    if (node == null || !node.isNumber() || Math.abs(node.asDouble()) > max) {
      throw new InvalidTelemetryMessageException(
          "Missing or invalid field position." + field + ".");
    }
    return node.asDouble();
  }

  private static Instant instant(String value) {
    try {
      return Instant.parse(value);
    } catch (DateTimeParseException notATimestamp) {
      throw new InvalidTelemetryMessageException("Invalid field emittedAt.", notATimestamp);
    }
  }

  private static LockState lockState(JsonNode reading) {
    try {
      return LockState.valueOf(requiredText(reading, "lockState"));
    } catch (IllegalArgumentException | InvalidTelemetryMessageException notALockState) {
      throw new InvalidTelemetryMessageException("Missing or invalid field lockState.");
    }
  }

  private static int battery(JsonNode reading) {
    var node = reading.get("batteryPct");
    if (node == null || !node.isInt() || node.asInt() < MIN_BATTERY || node.asInt() > MAX_BATTERY) {
      throw new InvalidTelemetryMessageException("Missing or invalid field batteryPct.");
    }
    return node.asInt();
  }
}
