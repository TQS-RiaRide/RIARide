package com.riaride.telemetry.internal.application;

import java.time.Instant;

// One telemetry reading in the platform's terms, with no trace of the simulator's protocol or
// message format: the adapter that received it has already parsed and validated it. hubId is null
// while the vehicle is ridden. latitude and longitude are in degrees.
public record TelemetryReading(
    String vehicleCode,
    String messageId,
    Instant emittedAt,
    int batteryPct,
    String hubId,
    LockState lockState,
    double latitude,
    double longitude) {}
