package com.riaride.trips.internal.web;

import com.riaride.trips.internal.application.TripOvertime;
import com.riaride.trips.internal.domain.Trip;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

// status is STARTING until telemetry confirms the unlock, then IN_USE, or FAILED (RIA-54), and
// ENDED once the bike is returned (RIA-55). startedAt is null until the trip is in use; endedAt and
// endHubId are null until it ends.
record TripResponse(
    UUID id,
    String status,
    String vehicleCode,
    Instant requestedAt,
    Instant startedAt,
    Instant endedAt,
    UUID endHubId,
    Instant overtimeStartsAt,
    Overtime overtime) {

  // overtimeStartsAt is null until the trip is in use (RIA-88): the earliest of the maximum
  // duration, the pass expiry and the end of the stay. overtime is null until the trip ends.
  record Overtime(long blocks, long amountCents, String status) {}

  static TripResponse from(Trip trip, Optional<TripOvertime> overtime) {
    var outcome = overtime.map(TripOvertime::outcome);
    return new TripResponse(
        trip.getId(),
        trip.getStatus().name(),
        trip.getVehicleCode(),
        trip.getRequestedAt(),
        trip.getStartedAt(),
        trip.getEndedAt(),
        trip.getEndHubId(),
        overtime.map(TripOvertime::startsAt).orElse(null),
        outcome
            .map(o -> new Overtime(o.blocks(), o.amountCents(), o.status().name()))
            .orElse(null));
  }
}
