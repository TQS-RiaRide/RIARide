package com.riaride.telemetry;

import java.time.Instant;

/**
 * A telemetry reading for one vehicle, as the simulator reported it.
 *
 * <p>The fleet module keeps the latest vehicle state from it (architecture, section 5).
 *
 * @param vehicleCode the vehicle's code, from the MQTT topic
 * @param messageId the message's id, a UUID, used to ignore a redelivered message (RIA-58)
 * @param emittedAt when the simulator took the reading
 * @param batteryPct the battery level, in percent
 * @param hubId the hub the vehicle is at, a UUID, or {@code null} while it is ridden
 * @param lockState {@code LOCKED} or {@code UNLOCKED}
 * @param latitude the latitude, in degrees
 * @param longitude the longitude, in degrees
 */
public record VehicleTelemetryReceived(
    String vehicleCode,
    String messageId,
    Instant emittedAt,
    int batteryPct,
    String hubId,
    String lockState,
    double latitude,
    double longitude) {}
