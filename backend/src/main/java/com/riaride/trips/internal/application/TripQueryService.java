package com.riaride.trips.internal.application;

import com.riaride.accounts.GuestDirectory;
import com.riaride.trips.internal.domain.Trip;
import com.riaride.trips.internal.persistence.TripRepository;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Reads a guest's own trip, so the client can follow it from STARTING to IN_USE or FAILED (RIA-54),
 * and lists their trips for the dashboard, active and past (RIA-107).
 */
@Service
public class TripQueryService {

  private final GuestDirectory guests;
  private final TripRepository trips;

  /** Creates the service with its collaborators. */
  public TripQueryService(GuestDirectory guests, TripRepository trips) {
    this.guests = guests;
    this.trips = trips;
  }

  /**
   * Finds one of the guest's trips.
   *
   * @param keycloakId the guest's Keycloak user id
   * @param tripId the trip to read
   * @return the trip, or empty when it does not exist, belongs to someone else, or the user is not
   *     a guest
   */
  @Transactional(readOnly = true)
  public Optional<Trip> findForGuest(String keycloakId, UUID tripId) {
    return guests
        .findGuestId(keycloakId)
        .flatMap(guestId -> trips.findByIdAndGuestId(tripId, guestId));
  }

  /**
   * Lists the guest's trips, newest first, at most 100.
   *
   * @param keycloakId the guest's Keycloak user id
   * @return the trips, or an empty list when the user is not a guest
   */
  @Transactional(readOnly = true)
  public List<Trip> listForGuest(String keycloakId) {
    return guests
        .findGuestId(keycloakId)
        .map(trips::findTop100ByGuestIdOrderByRequestedAtDescIdDesc)
        .orElse(List.of());
  }
}
