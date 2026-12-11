package com.riaride.backoffice.internal.domain;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.TreeSet;
import java.util.UUID;

/**
 * Where a bike was at any time, from its trips, for the service KPIs (RIA-122).
 *
 * <p>A bike's time and its tickets count for the hub it was at then, so a closed month never
 * changes when the bike moves later (Product Owner decision, RIA-1130). A bike moves only when a
 * trip ends, to the hub the trip ended at. While it is ridden it counts for the hub it left from,
 * as its trip does. Before its first trip it was at the hub that trip started from, and a bike that
 * never made a trip is at the hub it is at now.
 */
public final class BikeWhereabouts {

  private final Instant registeredAt;
  private final UUID currentHubId;
  private final List<BikeTrip> trips;

  /**
   * Creates the whereabouts of a bike.
   *
   * @param registeredAt when the bike was registered, before which it was nowhere
   * @param currentHubId the hub it is at now, or null while it is ridden
   * @param trips its trips, in any order
   */
  public BikeWhereabouts(Instant registeredAt, UUID currentHubId, List<BikeTrip> trips) {
    this.registeredAt = registeredAt;
    this.currentHubId = currentHubId;
    this.trips = trips.stream().sorted(Comparator.comparing(BikeTrip::startedAt)).toList();
  }

  /**
   * Returns the hub the bike was at, at the given time.
   *
   * @return the hub, or empty when it cannot be known (never in a trip and ridden now)
   */
  public Optional<UUID> hubAt(Instant time) {
    BikeTrip last = null;
    for (BikeTrip trip : trips) {
      if (trip.startedAt().isAfter(time)) {
        break;
      }
      last = trip;
    }
    if (last == null) {
      return Optional.ofNullable(trips.isEmpty() ? currentHubId : trips.getFirst().fromHubId());
    }
    return Optional.ofNullable(last.isInUseAt(time) ? last.fromHubId() : last.toHubId());
  }

  /**
   * Returns the hubs the bike was at between two times, and for how long, once it was registered.
   * Consecutive times at the same hub are one period.
   *
   * @param from the start, inclusive
   * @param to the end, exclusive
   * @return the periods, in time order
   */
  public List<HubPeriod> periodsBetween(Instant from, Instant to) {
    Instant start = registeredAt.isAfter(from) ? registeredAt : from;
    if (!start.isBefore(to)) {
      return List.of();
    }
    var changes = new TreeSet<Instant>();
    changes.add(start);
    for (BikeTrip trip : trips) {
      addIfBetween(changes, trip.startedAt(), start, to);
      if (trip.endedAt() != null) {
        addIfBetween(changes, trip.endedAt(), start, to);
      }
    }
    changes.add(to);
    var periods = new ArrayList<HubPeriod>();
    Instant periodStart = null;
    UUID periodHub = null;
    for (Instant change : changes) {
      UUID hub = change.equals(to) ? null : hubAt(change).orElse(null);
      if (periodStart != null && (change.equals(to) || !sameHub(hub, periodHub))) {
        if (periodHub != null) {
          periods.add(new HubPeriod(periodHub, periodStart, change));
        }
        periodStart = null;
      }
      if (periodStart == null && !change.equals(to)) {
        periodStart = change;
        periodHub = hub;
      }
    }
    return periods;
  }

  private static void addIfBetween(
      TreeSet<Instant> changes, Instant time, Instant from, Instant to) {
    if (time.isAfter(from) && time.isBefore(to)) {
      changes.add(time);
    }
  }

  private static boolean sameHub(UUID a, UUID b) {
    return a == null ? b == null : a.equals(b);
  }
}
