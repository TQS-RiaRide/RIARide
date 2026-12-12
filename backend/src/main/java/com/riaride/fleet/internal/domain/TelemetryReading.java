package com.riaride.fleet.internal.domain;

import java.time.Instant;
import java.util.UUID;

/**
 * One telemetry reading for a vehicle (RIA-58). reportedHubId is the hub the simulator says the
 * vehicle is at, null while it is ridden; latitude and longitude are in degrees.
 */
public record TelemetryReading(
    UUID messageId,
    Instant readAt,
    BatteryLevel battery,
    LockState lockState,
    UUID reportedHubId,
    double latitude,
    double longitude) {}
