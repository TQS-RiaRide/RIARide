package com.riaride.trips;

import java.time.Instant;
import java.util.List;

/** Public API of the trips module for the backoffice's service KPIs (RIA-122). */
public interface TripStatistics {

  /**
   * Returns the trips that started in [from, to), per start hub, with their whole trip time.
   *
   * <p>An ended trip adds its whole trip time, even past {@code to}; a trip still in use counts
   * with none yet. A trip that failed to start is not counted. A hub where no trip started is not
   * listed.
   *
   * @param from the start of the period, inclusive
   * @param to the end of the period, exclusive
   * @return one entry per hub where a trip started in the period
   */
  List<HubTripTotals> tripsStartedByStartHub(Instant from, Instant to);

  /**
   * Returns the started trips that tell where each bike was in [from, to), in the order they
   * started, with the hubs they went between (RIA-1130): those that overlap the period, and for
   * each bike the last one that ended before it and the first one that started after it. A trip
   * that failed to start moved no bike and is left out.
   *
   * @param from the start of the period, inclusive
   * @param to the end of the period, exclusive
   * @return the trips, ended or still in use
   */
  List<StartedTrip> startedTripsAround(Instant from, Instant to);
}
