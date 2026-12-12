package com.riaride.maintenance;

import java.time.Instant;
import java.util.UUID;

/**
 * A maintenance ticket closed after the repair (RIA-122).
 *
 * @param vehicleId the bike the ticket was for
 * @param openedAt when the ticket was opened
 * @param resolvedAt when the ticket was closed
 * @param slaDueAt the ticket's SLA deadline
 */
public record RepairedTicket(
    UUID vehicleId, Instant openedAt, Instant resolvedAt, Instant slaDueAt) {}
