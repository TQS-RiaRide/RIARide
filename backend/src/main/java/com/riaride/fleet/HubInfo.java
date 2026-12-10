package com.riaride.fleet;

import java.util.UUID;

/**
 * A hub as other modules see it (RIA-115, RIA-116).
 *
 * @param id the hub's id
 * @param name the hub's name
 * @param hotelId the hub's hotel, or null for a tourist spot
 * @param bookableBikes how many bikes a guest can book there now: available, with enough battery
 *     (BR12)
 */
public record HubInfo(UUID id, String name, UUID hotelId, int bookableBikes) {}
