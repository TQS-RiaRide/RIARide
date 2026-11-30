package com.riaride.trips.internal.application;

import java.time.Instant;

// What a guest is told about a started trip's overtime (RIA-88, RIA-89): when it starts, and,
// once the trip ended, its outcome (null until then).
public record TripOvertime(Instant startsAt, OvertimeOutcome outcome) {}
