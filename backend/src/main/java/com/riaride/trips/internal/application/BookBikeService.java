package com.riaride.trips.internal.application;

import com.riaride.accounts.GuestDirectory;
import com.riaride.fleet.VehicleReservations;
import com.riaride.passes.PassUsage;
import com.riaride.passes.UsageRules;
import com.riaride.trips.internal.domain.Reservation;
import com.riaride.trips.internal.domain.ReservationStatus;
import com.riaride.trips.internal.domain.TripStatus;
import com.riaride.trips.internal.persistence.ReservationRepository;
import com.riaride.trips.internal.persistence.TripRepository;
import com.riaride.trips.internal.persistence.ViolatedConstraint;
import java.time.Clock;
import java.time.Instant;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Books a bike in advance (RIA-90, BR11).
 *
 * <p>A guest with an active stay (BR1) and a usable pass reserves an available bike with enough
 * battery (BR12), and it is held for the pass for the configured hold ({@code
 * riaride.trips.reservation-hold}, 15 minutes). Starting a trip on that bike within the hold uses
 * the booking (StartTripService); once the hold ends unused, ReservationExpiryJob expires it and
 * the bike is available again. The pass stays inactive until the first trip (BR4).
 *
 * <p>A pass holds one bike at a time (BR6): a pass with a trip in progress or a bike still held
 * cannot book another. A hold that already ended is expired here first, and its bike released, even
 * if ReservationExpiryJob has not run yet. Two bookings of the same bike are settled by the vehicle
 * row lock in fleet; two bookings for the same pass at once by the unique index
 * uq_reservation_active_per_pass, whose violation is the same refusal as the check. Any other
 * constraint violation is unexpected and passed on.
 */
@Service
public class BookBikeService {

  private static final String RESERVATION_ACTIVE_PER_PASS = "uq_reservation_active_per_pass";

  private final GuestDirectory guests;
  private final PassUsage passes;
  private final UsageRules usageRules;
  private final VehicleReservations vehicles;
  private final ReservationRepository reservations;
  private final TripRepository trips;
  private final Clock clock;
  private final TripsProperties properties;

  /**
   * Creates the service with its collaborators.
   *
   * @param properties supplies how long a booked bike is held (BR11)
   */
  public BookBikeService(
      GuestDirectory guests,
      PassUsage passes,
      UsageRules usageRules,
      VehicleReservations vehicles,
      ReservationRepository reservations,
      TripRepository trips,
      Clock clock,
      TripsProperties properties) {
    this.guests = guests;
    this.passes = passes;
    this.usageRules = usageRules;
    this.vehicles = vehicles;
    this.reservations = reservations;
    this.trips = trips;
    this.clock = clock;
    this.properties = properties;
  }

  /**
   * Books the bike for the guest's usable pass, in one transaction.
   *
   * @param command the guest and the code of the bike to book
   * @return the new {@code ACTIVE} reservation, which expires once the hold has passed
   * @throws NoActiveStayException if the user is not a guest with an active stay (BR1)
   * @throws NoUsablePassException if the guest has no usable pass
   * @throws TripAlreadyInProgressException if the pass has a trip starting or in use (BR6)
   * @throws ReservationAlreadyHeldException if the pass still holds a bike, also when a concurrent
   *     booking for the same pass won (BR6, BR11)
   * @throws com.riaride.fleet.VehicleNotFoundException if no bike has this code
   * @throws com.riaride.fleet.VehicleNotBookableException if the bike is not available or its
   *     battery is too low (BR12)
   * @throws org.springframework.dao.DataIntegrityViolationException if any other database
   *     constraint refuses the reservation
   */
  @Transactional
  public Reservation book(BookBikeCommand command) {
    var guest =
        guests.findActiveGuest(command.keycloakId()).orElseThrow(NoActiveStayException::new);
    var pass = passes.findUsablePass(guest.guestId()).orElseThrow(NoUsablePassException::new);
    if (trips.existsByPassIdAndStatusIn(pass.passId(), TripStatus.ACTIVE)) {
      throw new TripAlreadyInProgressException();
    }
    var now = clock.instant();
    var held =
        reservations
            .findByPassIdAndStatus(pass.passId(), ReservationStatus.ACTIVE)
            .filter(reservation -> isStillHeld(reservation, now));
    if (held.isPresent()) {
      throw new ReservationAlreadyHeldException();
    }
    var vehicleType = vehicles.requireTypeByCode(command.vehicleCode());
    if (!usageRules.isVehicleTypeAllowed(guest.hotelId(), vehicleType)) {
      throw new VehicleTypeNotAllowedException(vehicleType);
    }
    var bike = vehicles.reserve(command.vehicleCode());
    try {
      return reservations.saveAndFlush(
          Reservation.hold(pass.passId(), bike, now, properties.reservationHold()));
    } catch (DataIntegrityViolationException refused) {
      // A concurrent booking for the same pass is the same refusal as the check above. The bike's
      // row is locked, so another guest cannot reserve it meanwhile. Any other constraint is
      // passed on: TripProblemHandler logs it and answers 500, rather than telling the guest they
      // hold a booking they do not have. Either way the transaction rolls back, bike included.
      if (isReservationActivePerPass(refused)) {
        throw new ReservationAlreadyHeldException();
      }
      throw refused;
    }
  }

  private static boolean isReservationActivePerPass(DataIntegrityViolationException refused) {
    return ViolatedConstraint.of(refused)
        .filter(RESERVATION_ACTIVE_PER_PASS::equalsIgnoreCase)
        .isPresent();
  }

  // An expired hold ends before a new bike is reserved: flushed first, so the pass's partial unique
  // index (uq_reservation_active_per_pass) is free for the new reservation.
  private boolean isStillHeld(Reservation reservation, Instant now) {
    if (!reservation.isExpiredAt(now)) {
      return true;
    }
    reservation.expire();
    reservations.saveAndFlush(reservation);
    vehicles.release(reservation.getVehicleId());
    return false;
  }
}
