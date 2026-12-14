package com.riaride.backoffice.internal.application;

import com.riaride.backoffice.internal.domain.InvalidRouteException;
import com.riaride.backoffice.internal.domain.SuggestedRoute;
import com.riaride.backoffice.internal.persistence.SuggestedRouteRepository;
import com.riaride.fleet.HubLookup;
import java.time.Clock;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Publishes a suggested route (RIA-115).
 *
 * <p>The route's own rules come first, so a manager is told what is wrong with it before whether
 * its hotel is theirs.
 */
@Service
public class PublishRouteService {

  private final SuggestedRouteRepository routes;
  private final HubLookup hubs;
  private final Clock clock;

  /** Creates the service with its route repository, hub lookup and clock. */
  public PublishRouteService(SuggestedRouteRepository routes, HubLookup hubs, Clock clock) {
    this.routes = routes;
    this.hubs = hubs;
    this.clock = clock;
  }

  /**
   * Checks and saves a new suggested route, published now.
   *
   * @param command the route's name and stops
   * @param publisher who publishes it, which decides the hotels they may publish from
   * @return the saved route with its stops' names and the bikes bookable at its first stop
   * @throws InvalidRouteException if a stop is not a hub of the network, or the route breaks one of
   *     the rules of {@link SuggestedRoute#publish}
   * @throws RouteHotelNotManagedException if the publisher may not publish from the route's hotel
   */
  @Transactional
  public RouteView publish(PublishRouteCommand command, RoutePublisher publisher) {
    var resolved = RouteStops.resolve(hubs, command.hubIds());
    var route = SuggestedRoute.publish(command.name(), resolved.stops(), clock.instant());
    if (!publisher.mayPublishFrom(route.getHotelId())) {
      throw new RouteHotelNotManagedException();
    }
    return RouteView.of(routes.save(route), resolved.hubs());
  }
}
