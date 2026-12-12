package com.riaride.backoffice.internal.application;

import java.util.UUID;

/**
 * A stop of a route as guests and staff see it (RIA-116).
 *
 * @param hubId the stop's hub
 * @param name the hub's name, or {@code null} if the hub was not found
 */
public record RouteStopView(UUID hubId, String name) {}
