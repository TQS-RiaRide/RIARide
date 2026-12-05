package com.riaride.backoffice.internal.web;

import com.riaride.backoffice.internal.application.RouteView;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

// A suggested route: its hubs in order and the bikes a guest can book at the first one now.
record RouteResponse(
    UUID id,
    String name,
    UUID hotelId,
    Instant publishedAt,
    List<Stop> stops,
    int bookableBikesAtStart) {

  record Stop(UUID hubId, String name) {}

  static RouteResponse from(RouteView route) {
    return new RouteResponse(
        route.id(),
        route.name(),
        route.hotelId(),
        route.publishedAt(),
        route.stops().stream().map(stop -> new Stop(stop.hubId(), stop.name())).toList(),
        route.bookableBikesAtStart());
  }
}
