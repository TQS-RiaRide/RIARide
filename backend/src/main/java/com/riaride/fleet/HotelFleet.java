package com.riaride.fleet;

import java.util.List;

// Public API of the fleet module for the backoffice's service KPIs (RIA-122). Bikes keep only their
// current hub, so a bike counts for the hotel of the hub it is docked at now; a ridden or retired
// bike, or one at a tourist spot, counts for no hotel.
public interface HotelFleet {

  // The hubs of the hotels; tourist spots belong to no hotel and are left out.
  List<HotelHub> hotelHubs();

  // The bikes docked at a hotel's hub, retired ones left out.
  List<HotelBike> bikesAtHotelHubs();
}
