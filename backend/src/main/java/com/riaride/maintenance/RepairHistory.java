package com.riaride.maintenance;

import java.time.Instant;
import java.util.List;

/** Public API of the maintenance module for the backoffice's service KPIs (RIA-122). */
public interface RepairHistory {

  /** Returns the tickets closed in [from, to), whenever they opened. */
  List<RepairedTicket> repairedBetween(Instant from, Instant to);
}
