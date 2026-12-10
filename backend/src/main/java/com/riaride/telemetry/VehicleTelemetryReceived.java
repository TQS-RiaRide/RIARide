package com.riaride.telemetry;

import java.time.Instant;

/**
 * A telemetry reading for one vehicle, as the simulator reported it.
 *
 * <p>The fleet module keeps the latest vehicle state from it (architecture, section 5).
 *
 * @param batteryPct the battery level, in percent
 * @param hubId the hub the vehicle is at, or {@code null} while it is ridden
 * @param lockState {@code LOCKED} or {@code UNLOCKED}
 */
public record VehicleTelemetryReceived(
    String vehicleCode,
    String messageId,
    Instant emittedAt,
    int batteryPct,
    String hubId,
    String lockState) {}
