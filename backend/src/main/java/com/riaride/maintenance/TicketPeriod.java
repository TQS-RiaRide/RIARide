package com.riaride.maintenance;

import java.time.Instant;
import java.util.UUID;

// When a maintenance ticket kept a bike out of service (RIA-122); resolvedAt is null while open.
public record TicketPeriod(UUID vehicleId, Instant openedAt, Instant resolvedAt) {}
