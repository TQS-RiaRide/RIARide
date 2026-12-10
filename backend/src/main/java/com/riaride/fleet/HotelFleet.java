package com.riaride.fleet;

import java.util.List;

/**
 * Public API of the fleet module for the backoffice's service KPIs (RIA-122).
 *
 * <p>Bikes keep only their current hub, so a bike counts for the hotel of the hub it is docked at
 * now; a ridden, retired or deactivated bike, or one at a tourist spot, counts for no hotel.
 */
public interface HotelFleet {

  /** Returns the hubs of the hotels; tourist spots belong to no hotel and are left out. */
  List<HotelHub> hotelHubs();

  /**
   * Returns the bikes of the hotels' fleets: docked at a hotel's hub, neither retired nor
   * deactivated.
   */
  List<HotelBike> bikesAtHotelHubs();
}
