package com.riaride.fleet.internal.application;

import com.riaride.fleet.HubRouteUsage;
import com.riaride.fleet.internal.persistence.HubRepository;
import com.riaride.fleet.internal.persistence.VehicleRepository;
import java.time.Clock;
import java.util.UUID;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Takes a hub with no bikes and on no suggested route out of the network (RIA-1149).
 *
 * <p>The hub is marked as removed, not deleted: trips, reservations and the KPIs of past months
 * reference it. The hub row is locked first, as when a bike is docked there or a route through it
 * is saved, so neither can happen between the checks and the removal.
 */
@Service
public class RemoveHubService {

  private final HubRepository hubs;
  private final VehicleRepository vehicles;
  private final HubRouteUsage routes;
  private final Clock clock;

  /** Creates the service with its repositories, the routes' answer and the clock. */
  public RemoveHubService(
      HubRepository hubs,
      VehicleRepository vehicles,
      // Implemented by the backoffice module, which a test of fleet's dependants does not start.
      @Lazy HubRouteUsage routes,
      Clock clock) {
    this.hubs = hubs;
    this.vehicles = vehicles;
    this.routes = routes;
    this.clock = clock;
  }

  /**
   * Removes the hub.
   *
   * @throws HubNotFoundException when no hub has this id, or it was already removed
   * @throws HubHasBikesException when a bike is docked there
   * @throws HubOnRouteException when a suggested route goes through it
   */
  @Transactional
  public void remove(UUID hubId) {
    var hub = hubs.findByIdForUpdate(hubId).orElseThrow(HubNotFoundException::new);
    if (vehicles.countByHubId(hub.getId()) > 0) {
      throw new HubHasBikesException();
    }
    if (routes.isOnRoute(hub.getId())) {
      throw new HubOnRouteException();
    }
    hub.remove(clock.instant());
  }
}
