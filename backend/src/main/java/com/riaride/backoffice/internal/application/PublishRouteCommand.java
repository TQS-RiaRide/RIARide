package com.riaride.backoffice.internal.application;

import java.util.List;
import java.util.UUID;

/**
 * A request to publish a suggested route (RIA-115).
 *
 * @param name the route's name, unvalidated
 * @param hubIds the hubs in the order the route visits them, the first and the last at the same
 *     hotel; may be {@code null}, which the route rules reject
 */
public record PublishRouteCommand(String name, List<UUID> hubIds) {}
