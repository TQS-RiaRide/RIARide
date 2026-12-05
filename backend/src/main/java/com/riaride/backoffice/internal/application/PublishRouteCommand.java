package com.riaride.backoffice.internal.application;

import java.util.List;
import java.util.UUID;

// The hubs in the order the route visits them, the first and the last at the same hotel.
public record PublishRouteCommand(String name, List<UUID> hubIds) {}
