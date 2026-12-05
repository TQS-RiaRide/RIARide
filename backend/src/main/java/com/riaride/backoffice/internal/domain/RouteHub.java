package com.riaride.backoffice.internal.domain;

import java.util.UUID;

// A stop of a route as the route checks it: the hub and its hotel, null for a tourist spot.
public record RouteHub(UUID hubId, UUID hotelId) {}
