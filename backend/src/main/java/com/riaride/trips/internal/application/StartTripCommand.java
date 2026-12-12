package com.riaride.trips.internal.application;

/**
 * The guest identified by {@code keycloakId} starts a trip now on the bike with this code (RIA-54).
 *
 * @param keycloakId the guest's Keycloak user id
 * @param vehicleCode the code of the bike to ride; case does not matter
 */
public record StartTripCommand(String keycloakId, String vehicleCode) {}
