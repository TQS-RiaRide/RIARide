package com.riaride.backoffice.internal.application;

import com.riaride.backoffice.internal.domain.InvalidRouteException;
import com.riaride.backoffice.internal.domain.RouteHub;
import com.riaride.fleet.HubInfo;
import com.riaride.fleet.HubLookup;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

// The stops of a route being published or changed, in order, with the hubs they name. The hubs are
// locked, so none is removed before the route is saved (RIA-1149).
record RouteStops(List<RouteHub> stops, Map<UUID, HubInfo> hubs) {

  static RouteStops resolve(HubLookup lookup, List<UUID> hubIds) {
    List<UUID> ids = hubIds == null ? List.of() : hubIds;
    Set<UUID> distinct = ids.stream().filter(Objects::nonNull).collect(Collectors.toSet());
    var found = RouteView.byId(distinct.isEmpty() ? List.of() : lookup.findAndLock(distinct));
    if (!ids.isEmpty() && !ids.stream().allMatch(found::containsKey)) {
      throw new InvalidRouteException("hubIds", "Every stop must be a hub of the network.");
    }
    return new RouteStops(
        ids.stream().map(id -> new RouteHub(id, found.get(id).hotelId())).toList(), found);
  }
}
