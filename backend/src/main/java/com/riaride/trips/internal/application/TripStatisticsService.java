package com.riaride.trips.internal.application;

import com.riaride.trips.HubTripTotals;
import com.riaride.trips.StartedTrip;
import com.riaride.trips.TripStatistics;
import com.riaride.trips.internal.persistence.TripRepository;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// Reads the trips started in a month, and where bikes went, for the backoffice's service KPIs
// (RIA-122, RIA-1130).
@Service
class TripStatisticsService implements TripStatistics {

  private final TripRepository trips;

  TripStatisticsService(TripRepository trips) {
    this.trips = trips;
  }

  @Override
  @Transactional(readOnly = true)
  public List<HubTripTotals> tripsStartedByStartHub(Instant from, Instant to) {
    return trips.totalsOfTripsStartedBetween(from, to).stream()
        .map(total ->
            new HubTripTotals(
                total.getHubId(), total.getTrips(), Duration.ofSeconds(total.getTripSeconds())))
        .toList();
  }

  @Override
  @Transactional(readOnly = true)
  public List<StartedTrip> startedTripsAround(Instant from, Instant to) {
    return trips.findStartedTripsAround(from, to);
  }
}
