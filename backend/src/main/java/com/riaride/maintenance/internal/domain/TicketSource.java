package com.riaride.maintenance.internal.domain;

/**
 * Who reported the fault: an operator (RIA-92), a bike through telemetry (RIA-97) or the guest who
 * rides it (RIA-133).
 */
public enum TicketSource {
  OPERATOR,
  TELEMETRY,
  GUEST
}
