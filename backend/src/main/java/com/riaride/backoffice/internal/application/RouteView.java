package com.riaride.backoffice.internal.application;

import com.riaride.backoffice.internal.domain.SuggestedRoute;
import com.riaride.fleet.HubInfo;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * A route as guests and staff see it (RIA-116): its hubs in order, and the bikes a guest can book
 * at the first one now (BR12).
 *
 * @param id the route's id
 * @param name the route's name
 * @param hotelId the hotel the route starts from and comes back to
 * @param publishedAt when the route was published
 * @param stops the route's stops in order
 * @param bookableBikesAtStart the bikes bookable now at the first stop, 0 if its hub was not found
 */
public record RouteView(
    UUID id,
    String name,
    UUID hotelId,
    Instant publishedAt,
    List<RouteStopView> stops,
    int bookableBikesAtStart) {

  static Map<UUID, HubInfo> byId(Collection<HubInfo> hubs) {
    return hubs.stream().collect(Collectors.toMap(HubInfo::id, Function.identity()));
  }

  // hubs holds every hub of the route; the foreign keys keep a stop's hub from being removed.
  static RouteView of(SuggestedRoute route, Map<UUID, HubInfo> hubs) {
    var stops =
        route.getHubIds().stream()
            .map(id -> new RouteStopView(id, hubs.containsKey(id) ? hubs.get(id).name() : null))
            .toList();
    var start = hubs.get(route.getHubIds().getFirst());
    return new RouteView(
        route.getId(),
        route.getName(),
        route.getHotelId(),
        route.getPublishedAt(),
        stops,
        start == null ? 0 : start.bookableBikes());
  }
}
