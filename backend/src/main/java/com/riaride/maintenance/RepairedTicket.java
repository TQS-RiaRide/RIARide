package com.riaride.maintenance;

import java.time.Instant;
import java.util.UUID;

// A maintenance ticket closed after the repair (RIA-122): when it opened, when it was closed, and
// its SLA deadline.
public record RepairedTicket(
    UUID vehicleId, Instant openedAt, Instant resolvedAt, Instant slaDueAt) {}
