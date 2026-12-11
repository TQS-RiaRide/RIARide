package com.riaride.fleet.internal.application;

import com.riaride.accounts.HotelDirectory;
import com.riaride.accounts.HotelSummary;
import com.riaride.fleet.internal.domain.Hub;
import com.riaride.fleet.internal.persistence.HubRepository;
import com.riaride.fleet.internal.persistence.VehicleRepository;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Renames and moves a hub (RIA-1149). Its kind, hotel and capacity stay as they are. */
@Service
public class UpdateHubService {

  private final HubRepository hubs;
  private final VehicleRepository vehicles;
  private final HotelDirectory hotels;

  /** Creates the service with its repositories and the hotel directory. */
  public UpdateHubService(HubRepository hubs, VehicleRepository vehicles, HotelDirectory hotels) {
    this.hubs = hubs;
    this.vehicles = vehicles;
    this.hotels = hotels;
  }

  /**
   * Changes the hub's name and position.
   *
   * <p>The unique index on hub.name is the final guard against a concurrent duplicate: the update
   * is flushed here, so its DataIntegrityViolationException reaches the caller.
   *
   * @return the changed hub with its hotel's name and the bikes docked there
   * @throws com.riaride.fleet.internal.domain.InvalidHubException when a detail is not valid
   * @throws HubNotFoundException when no hub has this id
   * @throws HubNameAlreadyInUseException when another hub has the new name
   */
  @Transactional
  public ListedHub update(UUID hubId, UpdateHubCommand command) {
    var name = Hub.validName(command.name());
    var hub = hubs.findByIdForUpdate(hubId).orElseThrow(HubNotFoundException::new);
    // Asked before the hub changes, so the query does not flush the new name first.
    if (!name.equals(hub.getName()) && hubs.existsByName(name)) {
      throw new HubNameAlreadyInUseException();
    }
    hub.revise(name, command.latitude(), command.longitude());
    hubs.flush();
    return new ListedHub(hub, hotelName(hub.getHotelId()), vehicles.countByHubId(hub.getId()));
  }

  private String hotelName(UUID hotelId) {
    return hotels.findAll().stream()
        .filter(hotel -> hotel.id().equals(hotelId))
        .map(HotelSummary::name)
        .findFirst()
        .orElse(null);
  }
}
