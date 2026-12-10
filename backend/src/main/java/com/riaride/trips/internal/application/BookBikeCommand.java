package com.riaride.trips.internal.application;

/**
 * The guest identified by {@code keycloakId} books the bike with this code (RIA-90).
 *
 * @param keycloakId the guest's Keycloak user id
 * @param vehicleCode the code of the bike to book; case does not matter
 */
public record BookBikeCommand(String keycloakId, String vehicleCode) {}
