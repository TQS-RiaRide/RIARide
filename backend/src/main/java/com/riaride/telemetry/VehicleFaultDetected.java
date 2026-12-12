package com.riaride.telemetry;

import java.time.Instant;
import java.util.UUID;

/**
 * A vehicle reported a fault over telemetry (RIA-97). faultCode is the name of the reported fault
 * code (BRAKES, FLAT_TYRE, BATTERY, LOCK or LIGHTS), as lockState is in VehicleTelemetryReceived,
 * so the event does not expose the module's internal types. messageId identifies the MQTT message,
 * so a listener can recognise a redelivery.
 */
public record VehicleFaultDetected(
    String vehicleCode, UUID messageId, Instant emittedAt, String faultCode, String description) {}
