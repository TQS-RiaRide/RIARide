package com.riaride.fleet.internal.application;

import static java.util.stream.Collectors.groupingBy;

import com.riaride.fleet.VehicleType;
import com.riaride.fleet.internal.domain.BookingBatteryPolicy;
import com.riaride.fleet.internal.domain.Hub;
import com.riaride.fleet.internal.domain.Vehicle;
import com.riaride.fleet.internal.persistence.HubRepository;
import com.riaride.fleet.internal.persistence.VehicleRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Collections;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Reads the hubs and their bikes for the public GBFS feed (RIA-1116).
 *
 * <p>Each hub is a GBFS station. A bike counts as available only when a guest could book it now
 * (BR12): docked, available and with enough battery. Every other docked bike, reserved, in
 * maintenance or with low battery, counts as disabled, so available and disabled add up to the
 * docked bikes, and the free docks are the hub's free slots (BR10).
 */
@Service
public class GbfsFeedService {

  private final HubRepository hubs;
  private final VehicleRepository vehicles;
  private final BookingBatteryPolicy policy;
  private final Clock clock;

  /** Creates the service with its repositories, the booking battery policy and the clock. */
  public GbfsFeedService(
      HubRepository hubs, VehicleRepository vehicles, BookingBatteryPolicy policy, Clock clock) {
    this.hubs = hubs;
    this.vehicles = vehicles;
    this.policy = policy;
    this.clock = clock;
  }

  /**
   * Returns now, to the second: the time of the files that list no hub.
   *
   * @return the current instant, to the second
   */
  public Instant now() {
    return clock.instant().truncatedTo(ChronoUnit.SECONDS);
  }

  /**
   * Returns every hub, ordered by name, without reading its bikes: the stations' fixed details.
   *
   * @return the hubs as GBFS station places, and when they were read, to the second
   */
  @Transactional(readOnly = true)
  public Places places() {
    var places =
        hubs.findAll().stream()
            .sorted(Comparator.comparing(Hub::getName))
            .map(hub ->
                new Place(
                    hub.getId(),
                    hub.getName(),
                    hub.getLatitude(),
                    hub.getLongitude(),
                    hub.getCapacity()))
            .toList();
    return new Places(now(), places);
  }

  /**
   * Returns every hub with its bikes now, ordered by name.
   *
   * @return the hubs as GBFS stations, and when they were read, to the second
   */
  @Transactional(readOnly = true)
  public Snapshot snapshot() {
    var all = hubs.findAll();
    var docked =
        all.isEmpty()
            ? Map.<UUID, List<Vehicle>>of()
            : vehicles.findByHubIdIn(all.stream().map(Hub::getId).toList()).stream()
                .collect(groupingBy(Vehicle::getHubId));
    var stations =
        all.stream()
            .sorted(Comparator.comparing(Hub::getName))
            .map(hub -> station(hub, docked.getOrDefault(hub.getId(), List.of())))
            .toList();
    return new Snapshot(now(), stations);
  }

  private Station station(Hub hub, List<Vehicle> vehiclesAtHub) {
    var availableByType = new EnumMap<VehicleType, Integer>(VehicleType.class);
    for (var type : VehicleType.values()) {
      availableByType.put(type, 0);
    }
    var available = 0;
    for (var vehicle : vehiclesAtHub) {
      if (vehicle.isBookable(policy)) {
        available++;
        availableByType.merge(vehicle.getType(), 1, Integer::sum);
      }
    }
    return new Station(
        hub.getId(),
        hub.getName(),
        hub.getLatitude(),
        hub.getLongitude(),
        hub.getCapacity(),
        available,
        Collections.unmodifiableMap(availableByType),
        vehiclesAtHub.size() - available,
        Math.max(0, hub.getCapacity() - vehiclesAtHub.size()));
  }

  /**
   * The hubs' fixed details at one moment.
   *
   * @param readAt when they were read, to the second
   * @param places the hubs, ordered by name
   */
  public record Places(Instant readAt, List<Place> places) {}

  /**
   * One hub's fixed details as a GBFS station: no bikes.
   *
   * @param id the hub's id, the station id
   * @param name the hub's name
   * @param latitude the hub's latitude
   * @param longitude the hub's longitude
   * @param capacity the hub's slots
   */
  public record Place(UUID id, String name, double latitude, double longitude, int capacity) {}

  /**
   * The hubs as GBFS stations at one moment.
   *
   * @param readAt when they were read, to the second
   * @param stations the hubs, ordered by name
   */
  public record Snapshot(Instant readAt, List<Station> stations) {}

  /**
   * One hub as a GBFS station.
   *
   * @param id the hub's id, the station id
   * @param name the hub's name
   * @param latitude the hub's latitude
   * @param longitude the hub's longitude
   * @param capacity the hub's slots
   * @param availableBikes the docked vehicles a guest could book now (BR12)
   * @param availableByType the bookable vehicles grouped by type (RIA-3823)
   * @param disabledBikes the other docked vehicles
   * @param freeDocks the free slots, where a trip can end (BR10)
   */
  public record Station(
      UUID id,
      String name,
      double latitude,
      double longitude,
      int capacity,
      int availableBikes,
      Map<VehicleType, Integer> availableByType,
      int disabledBikes,
      int freeDocks) {}
}
