package com.riaride.trips;

import java.time.Instant;
import java.util.List;

// Public API of the trips module for the backoffice's service KPIs (RIA-122).
public interface TripStatistics {

  // The trips that started in [from, to), per start hub, with their whole trip time; a trip still
  // in use counts with none yet. A hub where no trip started is not listed.
  List<HubTripTotals> tripsStartedByStartHub(Instant from, Instant to);
}
