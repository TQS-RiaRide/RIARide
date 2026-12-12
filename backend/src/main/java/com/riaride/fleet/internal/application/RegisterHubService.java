package com.riaride.fleet.internal.application;

import com.riaride.accounts.HotelDirectory;
import com.riaride.accounts.HotelSummary;
import com.riaride.fleet.internal.domain.Hub;
import com.riaride.fleet.internal.domain.InvalidHubException;
import com.riaride.fleet.internal.persistence.HubRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Registers a hub at a hotel of the group or at a tourist spot (RIA-56). */
@Service
public class RegisterHubService {

  private final HubRepository hubs;
  private final HotelDirectory hotels;

  /** Creates the service with the hub repository and the hotel directory. */
  public RegisterHubService(HubRepository hubs, HotelDirectory hotels) {
    this.hubs = hubs;
    this.hotels = hotels;
  }

  /**
   * Registers the hub, resolving its hotel by name.
   *
   * <p>The unique constraint on hub.name is the final guard against a concurrent duplicate: the
   * insert is flushed here, so its DataIntegrityViolationException reaches the caller.
   *
   * @return the stored hub with its hotel's name (null for a tourist spot)
   * @throws InvalidHubException when a detail breaks a rule of {@link Hub#register}, a tourist spot
   *     names a hotel, or no hotel of the group has the given name
   * @throws HubNameAlreadyInUseException when another hub already has this name
   * @throws org.springframework.dao.DataIntegrityViolationException when a concurrent request
   *     stored a hub with the same name first
   */
  @Transactional
  public RegisteredHub register(RegisterHubCommand command) {
    Hub.requireNoHotelForTouristSpot(command.kind(), command.hotelName() != null);
    var hotel = command.hotelName() == null ? null : hotelNamed(command.hotelName());
    var hub =
        Hub.register(
            command.name(),
            command.kind(),
            hotel == null ? null : hotel.id(),
            command.latitude(),
            command.longitude(),
            command.capacity());
    if (hubs.existsByName(hub.getName())) {
      throw new HubNameAlreadyInUseException();
    }
    return new RegisteredHub(hubs.saveAndFlush(hub), hotel == null ? null : hotel.name());
  }

  private HotelSummary hotelNamed(String name) {
    return hotels
        .findByName(name)
        .orElseThrow(
            () -> new InvalidHubException("hotel", "No hotel of the group has this name."));
  }
}
