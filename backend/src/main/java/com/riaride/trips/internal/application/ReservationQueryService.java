package com.riaride.trips.internal.application;

import com.riaride.accounts.GuestDirectory;
import com.riaride.passes.PassUsage;
import com.riaride.trips.internal.domain.Reservation;
import com.riaride.trips.internal.domain.ReservationStatus;
import com.riaride.trips.internal.persistence.ReservationRepository;
import java.time.Clock;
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
  private final Clock clock;

  /** Creates the service with its collaborators. */
  public ReservationQueryService(
      GuestDirectory guests, PassUsage passes, ReservationRepository reservations, Clock clock) {
    this.guests = guests;
    this.passes = passes;
    this.reservations = reservations;
    this.clock = clock;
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

  /**
   * Finds the booking that holds a bike for the guest now (RIA-1098).
   *
   * <p>The active one of their usable pass, as starting a trip uses it. A hold that is over (BR11)
   * is left out even before the expiry job marks it EXPIRED.
   */
  @Transactional(readOnly = true)
  public Optional<Reservation> currentForGuest(String keycloakId) {
    var now = clock.instant();
    return guests
        .findGuestId(keycloakId)
        .flatMap(passes::findUsablePass)
        .flatMap(
            pass -> reservations.readByPassIdAndStatus(pass.passId(), ReservationStatus.ACTIVE))
        .filter(reservation -> !reservation.isExpiredAt(now));
  }
}
