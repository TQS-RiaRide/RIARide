package com.riaride.trips.internal.application;

import java.time.Instant;

/**
 * What a guest is told about a started trip's overtime (RIA-88, RIA-89).
 *
 * @param startsAt when overtime starts for the trip (UTC instant)
 * @param outcome the overtime charged once the trip ended; null until then
 */
public record TripOvertime(Instant startsAt, OvertimeOutcome outcome) {}
