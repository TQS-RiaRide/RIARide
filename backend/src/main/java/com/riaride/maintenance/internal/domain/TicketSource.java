package com.riaride.maintenance.internal.domain;

/** Who reported the fault: an operator (RIA-92) or a bike through telemetry (RIA-97). */
public enum TicketSource {
  OPERATOR,
  TELEMETRY
}
