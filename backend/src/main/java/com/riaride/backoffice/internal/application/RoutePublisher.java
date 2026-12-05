package com.riaride.backoffice.internal.application;

import java.util.UUID;

// Who publishes a route (Product Owner, 2 December): an admin, from any hotel, or a hotel manager,
// from the hotel they manage. A manager whose token names no hotel manages none.
public record RoutePublisher(boolean isAdmin, UUID managedHotelId) {

  public static RoutePublisher admin() {
    return new RoutePublisher(true, null);
  }

  public static RoutePublisher managerOf(UUID hotelId) {
    return new RoutePublisher(false, hotelId);
  }

  boolean mayPublishFrom(UUID hotelId) {
    return isAdmin || (managedHotelId != null && managedHotelId.equals(hotelId));
  }
}
