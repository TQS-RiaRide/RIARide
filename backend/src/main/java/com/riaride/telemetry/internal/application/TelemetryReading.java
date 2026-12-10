package com.riaride.telemetry.internal.application;

import java.time.Instant;

/**
 * One telemetry reading in the platform's terms, with no trace of the simulator's protocol or
 * message format.
 *
 * <p>The adapter that received it has already parsed and validated it.
 *
 * @param batteryPct the battery level, in percent
 * @param hubId the hub the vehicle is at, or {@code null} while it is ridden
 */
public record TelemetryReading(
    String vehicleCode,
    String messageId,
    Instant emittedAt,
    int batteryPct,
    String hubId,
    LockState lockState) {}
