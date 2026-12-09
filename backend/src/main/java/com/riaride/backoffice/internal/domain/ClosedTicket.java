package com.riaride.backoffice.internal.domain;

import java.time.Duration;
import java.time.Instant;
import java.util.Objects;

/**
 * A maintenance ticket closed in the month, as the KPIs see it (RIA-122): the time it took to
 * repair the bike, and whether that was within the ticket's SLA deadline (24 hours, RIA-92).
 *
 * @param openedAt when the ticket was opened
 * @param resolvedAt when it was closed
 * @param slaDueAt its SLA deadline
 */
public record ClosedTicket(Instant openedAt, Instant resolvedAt, Instant slaDueAt) {

  /**
   * Checks the ticket's times.
   *
   * @throws NullPointerException if any time is {@code null}
   * @throws IllegalArgumentException if the ticket was closed before it opened
   */
  public ClosedTicket {
    Objects.requireNonNull(openedAt, "openedAt");
    Objects.requireNonNull(resolvedAt, "resolvedAt");
    Objects.requireNonNull(slaDueAt, "slaDueAt");
    if (resolvedAt.isBefore(openedAt)) {
      throw new IllegalArgumentException("a ticket cannot be closed before it opened");
    }
  }

  Duration repairTime() {
    return Duration.between(openedAt, resolvedAt);
  }

  // A ticket is out of SLA from the exact moment of its deadline (RIA-95, Product Owner decision),
  // so one closed at the deadline itself is late, as MaintenanceTicket.close marks it.
  boolean isWithinSla() {
    return resolvedAt.isBefore(slaDueAt);
  }
}
