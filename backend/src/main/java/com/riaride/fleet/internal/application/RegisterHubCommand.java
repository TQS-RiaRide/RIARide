package com.riaride.fleet.internal.application;

import com.riaride.fleet.internal.domain.HubKind;

/**
 * The details of a hub to register (RIA-56).
 *
 * @param name the hub's name
 * @param kind whether the hub is at a hotel or at a tourist spot
 * @param hotelName the name of the hotel a HOTEL hub belongs to, and null for a TOURIST_SPOT hub
 * @param latitude the latitude in decimal degrees
 * @param longitude the longitude in decimal degrees
 * @param capacity how many bikes the hub takes (BR10)
 */
public record RegisterHubCommand(
    String name, HubKind kind, String hotelName, double latitude, double longitude, int capacity) {}
