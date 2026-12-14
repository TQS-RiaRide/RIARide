package com.riaride.telemetry.internal.mqtt;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import tools.jackson.databind.json.JsonMapper;

// A registration in the simulator's format (contracts/mqtt/vehicle-registration.schema.json):
// published retained on riaride/vehicles/{code}/registration. hubId is null while the vehicle is
// ridden. emittedAt keeps milliseconds, as for commands (RIA-190).
record VehicleRegistrationMessage(
    String vehicleCode,
    String messageId,
    Instant emittedAt,
    String hubId,
    double latitude,
    double longitude) {

  static VehicleRegistrationMessage of(
      String vehicleCode, String hubId, double latitude, double longitude, Instant now) {
    return new VehicleRegistrationMessage(
        vehicleCode, UUID.randomUUID().toString(), now, hubId, latitude, longitude);
  }

  String topic() {
    return "riaride/vehicles/" + vehicleCode + "/registration";
  }

  byte[] payload(JsonMapper json) {
    var body =
        json.createObjectNode()
            .put("messageId", messageId)
            .put("emittedAt", emittedAt.truncatedTo(ChronoUnit.MILLIS).toString());
    if (hubId == null) {
      body.putNull("hubId");
    } else {
      body.put("hubId", hubId);
    }
    body.putObject("position").put("lat", latitude).put("lon", longitude);
    return json.writeValueAsString(body).getBytes(StandardCharsets.UTF_8);
  }
}
