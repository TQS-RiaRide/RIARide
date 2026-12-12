package com.riaride.fleet;

import java.util.List;

/**
 * Public API of the fleet module for the backoffice's service KPIs (RIA-122).
 *
 * <p>Bikes keep only their current hub; where a bike was earlier comes from its trips (RIA-1130). A
 * retired or deactivated bike counts for no hotel.
 */
public interface HotelFleet {

  /** Returns the hubs of the hotels; tourist spots belong to no hotel and are left out. */
  List<HotelHub> hotelHubs();

  /**
   * Returns the bikes of the fleet, neither retired nor deactivated, wherever they are now: at a
   * hotel's hub, at a tourist spot or ridden.
   */
  List<FleetBike> fleetBikes();
}
