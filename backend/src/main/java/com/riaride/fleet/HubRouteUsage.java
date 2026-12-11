package com.riaride.fleet;

import java.util.UUID;

/**
 * Tells the fleet module whether a suggested route goes through a hub (RIA-1149). The backoffice
 * module implements it, since it owns the routes and already depends on fleet.
 */
public interface HubRouteUsage {

  /** Returns whether a suggested route that is not deleted has the hub as a stop. */
  boolean isOnRoute(UUID hubId);
}
