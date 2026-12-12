package com.riaride.fleet.internal.application;

import com.riaride.fleet.internal.domain.Hub;

/**
 * A hub as the hub list shows it.
 *
 * @param hub the hub
 * @param hotelName the name of its hotel, or null for a tourist spot
 * @param dockedBikes the bikes docked there now
 */
public record ListedHub(Hub hub, String hotelName, long dockedBikes) {}
