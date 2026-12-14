package com.riaride.backoffice.internal.application;

import com.riaride.backoffice.internal.persistence.SuggestedRouteRepository;
import com.riaride.fleet.HubRouteUsage;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// Answers the fleet module before it removes a hub (RIA-1149).
@Service
class RoutesThroughHubs implements HubRouteUsage {

  private final SuggestedRouteRepository routes;

  RoutesThroughHubs(SuggestedRouteRepository routes) {
    this.routes = routes;
  }

  @Override
  @Transactional(readOnly = true)
  public boolean isOnRoute(UUID hubId) {
    return routes.goesThrough(hubId);
  }
}
