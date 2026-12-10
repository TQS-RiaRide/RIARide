package com.riaride.trips.internal.application;

import com.riaride.accounts.GuestDirectory;
import com.riaride.fleet.VehicleDocking;
import com.riaride.fleet.VehicleNotInUseException;
import com.riaride.passes.PassUsage;
import com.riaride.trips.internal.domain.Trip;
import com.riaride.trips.internal.domain.TripStatus;
import com.riaride.trips.internal.persistence.TripRepository;
import java.time.Clock;
import java.util.Optional;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Ends a guest's trip at a hub with a free slot (RIA-55, BR10).
 *
 * <p>The bike is docked and available, the trip is ENDED, and LOCK is sent at that hub once this
 * transaction commits. A full hub refuses the end, with the nearest hubs that have a free slot, and
 * the trip continues.
 *
 * <p>The guest may end their trip even after their stay ended: a bike still out at check-out has to
 * be returned (BR9). Locks are taken in the same order as telemetry: the vehicle row (fleet), then
 * the trip row, so a reading of the same bike never deadlocks with the end. The trip is first read
 * as a projection, which does not load it, so the locked read returns its current state. A
 * concurrent end of the same trip that won is seen under the vehicle lock (the bike is no longer in
 * use) or under the trip lock, and either way answers 409 Trip not in progress.
 *
 * <p>A pass that ended during the trip (BR8, BR9) is closed only now, once the trip has ended, in
 * the same transaction (RIA-89). Its row is locked last, after the trip, as
 * UnlockConfirmationListener does, so the two never deadlock.
 */
@Service
public class EndTripService {

  private final GuestDirectory guests;
  private final TripRepository trips;
  private final PassUsage passes;
  private final TripOvertimeReader overtime;
  private final VehicleDocking docking;
  private final ApplicationEventPublisher events;
  private final Clock clock;

  /** Creates the service with its collaborators. */
  public EndTripService(
      GuestDirectory guests,
      TripRepository trips,
      PassUsage passes,
      TripOvertimeReader overtime,
      VehicleDocking docking,
      ApplicationEventPublisher events,
      Clock clock) {
    this.guests = guests;
    this.trips = trips;
    this.passes = passes;
    this.overtime = overtime;
    this.docking = docking;
    this.events = events;
    this.clock = clock;
  }

  /**
   * Ends the guest's trip at the hub and records its overtime, in one transaction.
   *
   * <p>The overtime due is fixed now, with the settings in force, for the charge and the deposit
   * refund (RIA-114); the charge itself runs once the end commits.
   *
   * @param command the guest, the trip and the hub the bike is returned to
   * @return the ended trip, or empty when the trip does not exist or belongs to someone else
   * @throws TripNotInProgressException if the trip is not in use, also when a concurrent end of it
   *     won
   * @throws com.riaride.fleet.UnknownHubException if the hub does not exist
   * @throws com.riaride.fleet.HubWithoutFreeSlotException if every slot of the hub is taken (BR10);
   *     it names the nearest hubs with a free slot
   */
  @Transactional
  public Optional<Trip> end(EndTripCommand command) {
    var trip =
        guests
            .findGuestId(command.keycloakId())
            .flatMap(guestId -> trips.findStateByIdAndGuestId(command.tripId(), guestId));
    if (trip.isEmpty()) {
      return Optional.empty();
    }
    if (trip.get().getStatus() != TripStatus.IN_USE) {
      throw new TripNotInProgressException();
    }
    try {
      docking.dock(trip.get().getVehicleId(), command.hubId());
    } catch (VehicleNotInUseException alreadyDocked) {
      // A concurrent end of this trip docked the bike first and committed.
      throw new TripNotInProgressException();
    }
    var locked =
        trips.findByIdForUpdate(command.tripId()).orElseThrow(TripNotInProgressException::new);
    if (locked.getStatus() != TripStatus.IN_USE) {
      throw new TripNotInProgressException();
    }
    var endedAt = clock.instant();
    locked.end(command.hubId(), endedAt);
    // Fixed now, with the settings in force, for the charge and the deposit refund (RIA-114).
    locked.recordOvertime(overtime.overtimeCentsOf(locked));
    passes.closeIfEnded(locked.getPassId(), endedAt);
    events.publishEvent(new TripEnded(locked.getId(), locked.getVehicleCode(), command.hubId()));
    return Optional.of(locked);
  }
}
