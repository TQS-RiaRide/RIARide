package com.riaride.backoffice.internal.web;

import java.util.List;
import java.util.UUID;

// Its rules are checked by the domain (SuggestedRoute), so the API and the domain give the same
// reason.
record PublishRouteRequest(String name, List<UUID> hubIds) {}
