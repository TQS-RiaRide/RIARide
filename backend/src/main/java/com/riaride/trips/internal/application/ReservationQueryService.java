package com.riaride.trips.internal.application;

import com.riaride.accounts.GuestDirectory;
import com.riaride.passes.PassUsage;
import com.riaride.trips.internal.domain.Reservation;
import com.riaride.trips.internal.persistence.ReservationRepository;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Reads a guest's own booking, so the client can follow it from ACTIVE to USED or EXPIRED (RIA-90).
 *
 * <p>A reservation belongs to a pass, so it is the guest's when that pass is, whatever the pass's
 * status: the booking can still be read once the pass has expired or closed, or the guest holds a
 * newer pass.
 */
@Service
public class ReservationQueryService {

  private final GuestDirectory guests;
  private final PassUsage passes;
  private final ReservationRepository reservations;

  /** Creates the service with its collaborators. */
  public ReservationQueryService(
      GuestDirectory guests, PassUsage passes, ReservationRepository reservations) {
    this.guests = guests;
    this.passes = passes;
    this.reservations = reservations;
  }

  /**
   * Finds one of the guest's reservations.
   *
   * @param keycloakId the guest's Keycloak user id
   * @param reservationId the reservation to read
   * @return the reservation, or empty when it does not exist, its pass is another guest's, or the
   *     user is not a guest
   */
  @Transactional(readOnly = true)
  public Optional<Reservation> findForGuest(String keycloakId, UUID reservationId) {
    return guests
        .findGuestId(keycloakId)
        .flatMap(guestId ->
            reservations
                .findById(reservationId)
                .filter(reservation -> passes.belongsTo(reservation.getPassId(), guestId)));
  }
}
