package com.riaride.fleet.internal.application;

import com.riaride.fleet.HotelBike;
import com.riaride.fleet.HotelFleet;
import com.riaride.fleet.HotelHub;
import com.riaride.fleet.internal.persistence.HubRepository;
import com.riaride.fleet.internal.persistence.VehicleRepository;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// Reads the hotels' hubs and bikes for the backoffice's service KPIs (RIA-122).
@Service
class HotelFleetService implements HotelFleet {

  private final HubRepository hubs;
  private final VehicleRepository vehicles;

  HotelFleetService(HubRepository hubs, VehicleRepository vehicles) {
    this.hubs = hubs;
    this.vehicles = vehicles;
  }

  @Override
  @Transactional(readOnly = true)
  public List<HotelHub> hotelHubs() {
    return hubs.findHotelHubs();
  }

  @Override
  @Transactional(readOnly = true)
  public List<HotelBike> bikesAtHotelHubs() {
    return vehicles.findBikesAtHotelHubs();
  }
}
