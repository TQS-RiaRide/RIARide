package com.riaride.trips.internal.persistence;

import com.riaride.trips.internal.domain.TripStatus;
import java.util.UUID;

/**
 * What ending a trip needs before it locks the trip: its status and its bike (RIA-55).
 *
 * <p>A projection, so the trip itself is not loaded into the persistence context.
 */
public interface TripState {

  /** Returns the trip's status. */
  TripStatus getStatus();

  /** Returns the id of the trip's bike. */
  UUID getVehicleId();
}
