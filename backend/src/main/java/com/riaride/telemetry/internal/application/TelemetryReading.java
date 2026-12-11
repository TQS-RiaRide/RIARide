package com.riaride.telemetry.internal.application;

import java.time.Instant;

/**
 * One telemetry reading in the platform's terms, with no trace of the simulator's protocol or
 * message format.
 *
 * <p>The adapter that received it has already parsed and validated it.
 *
 * @param vehicleCode the vehicle's code
 * @param messageId the message's id, a UUID
 * @param emittedAt when the simulator took the reading
 * @param batteryPct the battery level, in percent
 * @param hubId the hub the vehicle is at, a UUID, or {@code null} while it is ridden
 * @param lockState whether the vehicle is locked
 * @param latitude the latitude, in degrees
 * @param longitude the longitude, in degrees
 */
public record TelemetryReading(
    String vehicleCode,
    String messageId,
    Instant emittedAt,
    int batteryPct,
    String hubId,
    LockState lockState,
    double latitude,
    double longitude) {}
