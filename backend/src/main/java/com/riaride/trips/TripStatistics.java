package com.riaride.trips;

import java.time.Instant;
import java.util.List;

// Public API of the trips module for the backoffice's service KPIs (RIA-122).
public interface TripStatistics {

  // The trips that ended in [from, to), per end hub; ride time before from is not counted. A hub
  // where no trip ended is not listed.
  List<HubTripTotals> endedTripsByEndHub(Instant from, Instant to);
}
