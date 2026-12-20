package com.riaride.trips.internal.application;

import com.riaride.accounts.GuestDirectory;
import com.riaride.fleet.VehicleBatteryTooLowException;
import com.riaride.fleet.VehicleReservations;
import com.riaride.passes.PassUsage;
import com.riaride.passes.UsageRules;
import com.riaride.trips.internal.domain.Reservation;
import com.riaride.trips.internal.domain.ReservationStatus;
import com.riaride.trips.internal.domain.Trip;
import com.riaride.trips.internal.domain.TripStatus;
import com.riaride.trips.internal.persistence.ReservationRepository;
import com.riaride.trips.internal.persistence.TripRepository;
import java.time.Clock;
import java.time.Instant;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Starts a trip now (RIA-54).
 *
 * <p>A guest with an active stay (BR1) and a usable pass reserves the bike (BR11, BR12) and gets a
 * STARTING trip; UNLOCK is sent once this transaction commits. The checks here give the common
 * refusals a clear reason. Concurrent starts are settled by the database: the vehicle row lock lets
 * one guest reserve a bike, and the unique indexes allow one active reservation and one trip in
 * progress per pass (BR6).
 *
 * <p>A failed start leaves its reservation active, so the bike stays held for the pass: a retry on
 * the same bike reuses it, and another bike is refused until it expires (BR11). A held bike whose
 * battery fell below the minimum is refused and its hold ends (BR12, RIA-1155). An expired hold is
 * ended here, and its bike released, even if ReservationExpiryJob has not run yet; so is a hold
 * whose bike is no longer reserved.
 */
@Service
public class StartTripService {

  private final GuestDirectory guests;
  private final PassUsage passes;
  private final UsageRules usageRules;
  private final VehicleReservations vehicles;
  private final ReservationRepository reservations;
  private final TripRepository trips;
  private final ApplicationEventPublisher events;
  private final Clock clock;
  private final TripsProperties properties;

  /**
   * Creates the service with its collaborators.
   *
   * @param properties supplies how long a reserved bike is held (BR11)
   */
  public StartTripService(
      GuestDirectory guests,
      PassUsage passes,
      UsageRules usageRules,
      VehicleReservations vehicles,
      ReservationRepository reservations,
      TripRepository trips,
      ApplicationEventPublisher events,
      Clock clock,
      TripsProperties properties) {
    this.guests = guests;
    this.passes = passes;
    this.usageRules = usageRules;
    this.vehicles = vehicles;
    this.reservations = reservations;
    this.trips = trips;
    this.events = events;
    this.clock = clock;
    this.properties = properties;
  }

  /**
   * Requests the start of a trip on the bike, using the pass's booking of it if there is one.
   *
   * <p>The trip stays STARTING until telemetry confirms the unlock (BR13).
   *
   * @param command the guest and the code of the bike to ride
   * @return the new STARTING trip
   * @throws NoActiveStayException if the user is not a guest with an active stay (BR1)
   * @throws NoUsablePassException if the guest has no usable pass
   * @throws TripAlreadyInProgressException if the pass has a trip starting or in use (BR6)
   * @throws ReservationHeldForAnotherBikeException if the pass still holds a different bike (BR11)
   * @throws com.riaride.fleet.VehicleNotFoundException if no bike has this code
   * @throws com.riaride.fleet.VehicleNotBookableException if the bike is not available or its
   *     battery is too low (BR12)
   */
  @Transactional(
      noRollbackFor = {VehicleBatteryTooLowException.class, VehicleTypeNotAllowedException.class})
  public Trip start(StartTripCommand command) {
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
    Reservation reservation;
    if (held.isPresent()) {
      if (!held.get().isFor(command.vehicleCode())) {
        throw new ReservationHeldForAnotherBikeException();
      }
      reservation = held.get();
      requireVehicleTypeAllowedForHeld(guest.hotelId(), reservation);
      requireBatteryToRide(reservation);
    } else {
      var vehicleType = vehicles.requireTypeByCode(command.vehicleCode());
      if (!usageRules.isVehicleTypeAllowed(guest.hotelId(), vehicleType)) {
        throw new VehicleTypeNotAllowedException(vehicleType);
      }
      var bike = vehicles.reserve(command.vehicleCode());
      reservation =
          reservations.saveAndFlush(
              Reservation.hold(pass.passId(), bike, now, properties.reservationHold()));
    }
    var trip = trips.saveAndFlush(Trip.requestStart(reservation, guest.guestId(), now));
    events.publishEvent(new TripStartRequested(trip.getVehicleCode()));
    return trip;
  }

  // The hotel may have disallowed the held vehicle's type after booking (BR14). Cancel the hold
  // and release the vehicle so another guest can use it, committing that change while returning
  // 409.
  private void requireVehicleTypeAllowedForHeld(java.util.UUID hotelId, Reservation reservation) {
    var vehicleType = vehicles.requireTypeById(reservation.getVehicleId());
    if (!usageRules.isVehicleTypeAllowed(hotelId, vehicleType)) {
      reservation.cancel();
      reservations.saveAndFlush(reservation);
      vehicles.release(reservation.getVehicleId());
      throw new VehicleTypeNotAllowedException(vehicleType);
    }
  }

  // The held bike's battery may have fallen below the minimum while it was held (BR12, RIA-1155).
  // Then the hold ends and the bike is available again, so the guest can take another bike at
  // once; the start's transaction commits that, and the refusal still reaches the guest.
  private void requireBatteryToRide(Reservation reservation) {
    try {
      vehicles.requireBatteryToRide(reservation.getVehicleId());
    } catch (VehicleBatteryTooLowException tooLow) {
      reservation.cancel();
      reservations.saveAndFlush(reservation);
      vehicles.release(reservation.getVehicleId());
      throw tooLow;
    }
  }

  // An expired hold ends before a new bike is reserved: flushed first, so the pass's partial unique
  // index (uq_reservation_active_per_pass) is free for the new reservation. A hold whose bike is no
  // longer reserved (a ticket took it out of service before ReservationCancellationListener ran, or
  // the listener failed) is cancelled the same way, and its bike is left as it is (RIA-92).
  private boolean isStillHeld(Reservation reservation, Instant now) {
    if (reservation.isExpiredAt(now)) {
      reservation.expire();
      reservations.saveAndFlush(reservation);
      vehicles.release(reservation.getVehicleId());
      return false;
    }
    if (!vehicles.isReserved(reservation.getVehicleId())) {
      reservation.cancel();
      reservations.saveAndFlush(reservation);
      return false;
    }
    return true;
  }
}
