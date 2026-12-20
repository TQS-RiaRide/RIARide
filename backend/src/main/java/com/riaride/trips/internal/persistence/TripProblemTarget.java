package com.riaride.trips.internal.persistence;

import com.riaride.trips.internal.domain.TripStatus;
import java.time.Instant;
import java.util.UUID;

/**
 * What reporting a problem needs before it locks the trip (RIA-3830).
 *
 * <p>A projection, so the trip itself is not loaded into the persistence context before the vehicle
 * and trip rows are locked in order.
 */
public interface TripProblemTarget {

  /** Returns the trip's status. */
  TripStatus getStatus();

  /** Returns when the trip ended, or null if it has not ended. */
  Instant getEndedAt();

  /** Returns the code of the trip's bike. */
  String getVehicleCode();

  /** Returns the ticket already opened for this trip, or null if none was reported yet. */
  UUID getProblemTicketId();
}
