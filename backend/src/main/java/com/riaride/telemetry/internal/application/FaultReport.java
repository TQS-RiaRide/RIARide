package com.riaride.telemetry.internal.application;

import java.time.Instant;
import java.util.UUID;

/**
 * A fault reported by a vehicle (RIA-97), already parsed by an adapter and independent of the
 * message format it came in.
 */
public record FaultReport(
    String vehicleCode,
    UUID messageId,
    Instant emittedAt,
    FaultCode faultCode,
    String description) {}
