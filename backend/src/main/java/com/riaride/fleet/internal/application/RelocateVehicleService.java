package com.riaride.fleet.internal.application;

import com.riaride.fleet.UnknownHubException;
import com.riaride.fleet.VehicleNotFoundException;
import com.riaride.fleet.internal.domain.Vehicle;
import com.riaride.fleet.internal.persistence.HubRepository;
import com.riaride.fleet.internal.persistence.VehicleRepository;
import java.util.UUID;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Lets an operator move a docked bike to another hub (RIA-133, redistribution).
 *
 * <p>The vehicle row is locked first and the hub row second, as VehicleDockingService does, so the
 * destination's docked bikes are counted against its capacity under the lock (BR10): of two moves
 * to the last slot, the second is refused. The rules of which bike can move are in {@link
 * Vehicle#relocateTo}. Once the move commits, the bike is sent LOCK at the new hub.
 */
@Service
public class RelocateVehicleService {

  private final VehicleRepository vehicles;
  private final HubRepository hubs;
  private final ApplicationEventPublisher events;

  /** Creates the service with its repositories and the event publisher. */
  public RelocateVehicleService(
      VehicleRepository vehicles, HubRepository hubs, ApplicationEventPublisher events) {
    this.vehicles = vehicles;
    this.hubs = hubs;
    this.events = events;
  }

  /**
   * Moves the bike to the hub.
   *
   * @return the moved vehicle
   * @throws VehicleNotFoundException when no bike has this id
   * @throws UnknownHubException when no hub has this id
   * @throws com.riaride.fleet.internal.domain.VehicleNotRelocatableException when the bike is
   *     reserved, in use or retired
   * @throws HubFullException when every slot of the hub is taken
   */
  @Transactional
  public Vehicle relocate(UUID vehicleId, UUID hubId) {
    var vehicle =
        vehicles.findByIdForUpdate(vehicleId).orElseThrow(VehicleNotFoundException::withId);
    if (hubId.equals(vehicle.getHubId())) {
      return vehicle;
    }
    var hub = hubs.findByIdForUpdate(hubId).orElseThrow(UnknownHubException::new);
    if (vehicles.countByHubId(hub.getId()) >= hub.getCapacity()) {
      throw new HubFullException();
    }
    vehicle.relocateTo(hub.getId());
    events.publishEvent(new VehicleRelocated(vehicle.getCode(), hub.getId()));
    return vehicle;
  }
}
