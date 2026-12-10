package com.riaride.fleet.internal.application;

import com.riaride.fleet.internal.domain.Hub;
import com.riaride.fleet.internal.persistence.HubRepository;
import com.riaride.fleet.internal.persistence.VehicleRepository;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Changes how many bikes a hub takes (RIA-96, BR10).
 *
 * <p>The hub row is locked before its docked bikes are counted, as when a trip ends there
 * (VehicleDockingService), so a bike docked at the same time is counted either before the change or
 * against the new capacity, never against neither. A capacity below the bikes already docked is
 * refused: they would stay over the limit. Equal to them is allowed, and the hub is then full: the
 * next trip that tries to end there is refused.
 */
@Service
public class ChangeHubCapacityService {

  private final HubRepository hubs;
  private final VehicleRepository vehicles;

  /** Creates the service with its repositories. */
  public ChangeHubCapacityService(HubRepository hubs, VehicleRepository vehicles) {
    this.hubs = hubs;
    this.vehicles = vehicles;
  }

  /**
   * Sets the hub's capacity, if the editor may change the hub and the docked bikes still fit.
   *
   * <p>An invalid capacity is refused before the hub is read or locked.
   *
   * @param hubId the hub to change
   * @param capacity the new number of slots
   * @param editor who asks for the change
   * @return the changed hub with the bikes docked there when it changed
   * @throws com.riaride.fleet.internal.domain.InvalidHubException when the capacity is below 1
   * @throws HubNotFoundException when no hub has this id
   * @throws HubAccessDeniedException when the editor may not change this hub
   * @throws CapacityBelowDockedBikesException when more bikes than the new capacity are docked
   */
  @Transactional
  public HubCapacity changeCapacity(UUID hubId, int capacity, HubEditor editor) {
    // An invalid value is refused before the hub is read or locked.
    Hub.requireValidCapacity(capacity);
    var hub = hubs.findByIdForUpdate(hubId).orElseThrow(HubNotFoundException::new);
    if (!editor.canEdit(hub)) {
      throw new HubAccessDeniedException();
    }
    var docked = vehicles.countByHubId(hub.getId());
    if (capacity < docked) {
      throw new CapacityBelowDockedBikesException(docked);
    }
    hub.changeCapacity(capacity);
    return new HubCapacity(hub, docked);
  }
}
