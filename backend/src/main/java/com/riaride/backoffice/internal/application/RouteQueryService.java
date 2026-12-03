package com.riaride.backoffice.internal.application;

import com.riaride.backoffice.internal.domain.SuggestedRoute;
import com.riaride.backoffice.internal.persistence.SuggestedRouteRepository;
import com.riaride.fleet.HubLookup;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// Reads the suggested routes (RIA-116). Every route is listed, since a pass is valid on the whole
// network; those from the hotel of the guest's stay come first (Product Owner, 2 December), then
// by name. Three queries whatever the number of routes: the routes with their stops, then the
// hubs and their bikes.
@Service
public class RouteQueryService {

  private final SuggestedRouteRepository routes;
  private final HubLookup hubs;

  public RouteQueryService(SuggestedRouteRepository routes, HubLookup hubs) {
    this.routes = routes;
    this.hubs = hubs;
  }

  // preferredHotelId null: no hotel's routes come first.
  @Transactional(readOnly = true)
  public List<RouteView> routes(UUID preferredHotelId) {
    var all = routes.findAll();
    if (all.isEmpty()) {
      return List.of();
    }
    var ids = new HashSet<UUID>();
    all.forEach(route -> ids.addAll(route.getHubIds()));
    var found = RouteView.byId(hubs.find(ids));
    Comparator<SuggestedRoute> fromPreferredFirst =
        Comparator.comparing(route -> !route.getHotelId().equals(preferredHotelId));
    return all.stream()
        .sorted(
            fromPreferredFirst
                .thenComparing(SuggestedRoute::getName, String.CASE_INSENSITIVE_ORDER)
                .thenComparing(SuggestedRoute::getPublishedAt))
        .map(route -> RouteView.of(route, found))
        .toList();
  }

  @Transactional(readOnly = true)
  public RouteView route(UUID id) {
    var route = routes.findById(id).orElseThrow(RouteNotFoundException::new);
    return RouteView.of(route, RouteView.byId(hubs.find(new HashSet<>(route.getHubIds()))));
  }
}
