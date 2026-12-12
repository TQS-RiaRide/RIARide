package com.riaride.backoffice.internal.domain;

import java.util.UUID;

/**
 * A stop of a route as the route checks it: the hub and its hotel.
 *
 * @param hubId the stop's hub
 * @param hotelId the hub's hotel, or {@code null} for a tourist spot
 */
public record RouteHub(UUID hubId, UUID hotelId) {}
