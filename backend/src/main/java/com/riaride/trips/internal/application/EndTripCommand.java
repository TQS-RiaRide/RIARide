package com.riaride.trips.internal.application;

import java.util.UUID;

/**
 * The guest identified by {@code keycloakId} ends their trip at the hub (RIA-55).
 *
 * @param keycloakId the guest's Keycloak user id
 * @param tripId the trip to end
 * @param hubId the hub the bike is returned to
 */
public record EndTripCommand(String keycloakId, UUID tripId, UUID hubId) {}
