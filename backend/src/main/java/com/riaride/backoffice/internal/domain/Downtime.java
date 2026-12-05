package com.riaride.backoffice.internal.domain;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

// A maintenance ticket of a bike, as the KPIs see it (RIA-122): the bike is out of service from
// openedAt until resolvedAt, which is null while the ticket is open.
public record Downtime(UUID vehicleId, Instant openedAt, Instant resolvedAt) {

  public Downtime {
    Objects.requireNonNull(vehicleId, "vehicleId");
    Objects.requireNonNull(openedAt, "openedAt");
  }

  boolean isResolvedDuring(ReportingMonth month) {
    return resolvedAt != null
        && !resolvedAt.isBefore(month.from())
        && resolvedAt.isBefore(month.to());
  }
}
