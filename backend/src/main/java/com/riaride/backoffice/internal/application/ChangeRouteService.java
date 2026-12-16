package com.riaride.backoffice.internal.application;

import com.riaride.backoffice.internal.domain.SuggestedRoute;
import com.riaride.backoffice.internal.persistence.SuggestedRouteRepository;
import com.riaride.fleet.HubLookup;
import java.time.Clock;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Edits and deletes suggested routes (RIA-1149): a hotel manager those of their hotel, an admin
 * any.
 *
 * <p>Whose route it is comes first, so another hotel's manager learns nothing about the new
 * details.
 */
@Service
public class ChangeRouteService {

  private final SuggestedRouteRepository routes;
  private final HubLookup hubs;
  private final Clock clock;

  /** Creates the service with its route repository, hub lookup and clock. */
  public ChangeRouteService(SuggestedRouteRepository routes, HubLookup hubs, Clock clock) {
    this.routes = routes;
    this.hubs = hubs;
    this.clock = clock;
  }

  /**
   * Replaces a route's name and stops, under the rules of {@link SuggestedRoute#publish}.
   *
   * @return the changed route
   * @throws RouteNotFoundException if no route has this id
   * @throws RouteHotelNotManagedException if the editor does not manage the route's hotel, or the
   *     new stops start at a hotel they do not manage
   * @throws com.riaride.backoffice.internal.domain.InvalidRouteException if the new name or stops
   *     break a rule
   */
  @Transactional
  public RouteView change(UUID id, PublishRouteCommand command, RoutePublisher editor) {
    var route = managed(id, editor);
    var resolved = RouteStops.resolve(hubs, command.hubIds());
    var draft = SuggestedRoute.publish(command.name(), resolved.stops(), clock.instant());
    requireMayPublishFrom(editor, draft.getHotelId());
    route.revise(draft);
    return RouteView.of(route, resolved.hubs());
  }

  /**
   * Deletes a route.
   *
   * @throws RouteNotFoundException if no route has this id
   * @throws RouteHotelNotManagedException if the editor does not manage the route's hotel
   */
  @Transactional
  public void remove(UUID id, RoutePublisher editor) {
    managed(id, editor).remove(clock.instant());
  }

  private SuggestedRoute managed(UUID id, RoutePublisher editor) {
    var route = routes.findByIdForUpdate(id).orElseThrow(RouteNotFoundException::new);
    requireMayPublishFrom(editor, route.getHotelId());
    return route;
  }

  private static void requireMayPublishFrom(RoutePublisher editor, UUID hotelId) {
    if (!editor.mayPublishFrom(hotelId)) {
      throw new RouteHotelNotManagedException();
    }
  }
}
