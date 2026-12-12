package com.riaride.backoffice.internal.application;

import java.util.UUID;

/**
 * Who publishes a route (Product Owner, 2 December): an admin, from any hotel, or a hotel manager,
 * from the hotel they manage. A manager whose token names no hotel manages none.
 *
 * @param isAdmin whether the publisher is an admin
 * @param managedHotelId the hotel a manager manages, or {@code null} for an admin or a manager with
 *     no hotel
 */
public record RoutePublisher(boolean isAdmin, UUID managedHotelId) {

  /** Returns a publisher who may publish routes from any hotel. */
  public static RoutePublisher admin() {
    return new RoutePublisher(true, null);
  }

  /**
   * Returns a hotel manager who may publish routes only from the hotel they manage.
   *
   * @param hotelId the managed hotel, or {@code null} when the token names none
   * @return the manager as publisher
   */
  public static RoutePublisher managerOf(UUID hotelId) {
    return new RoutePublisher(false, hotelId);
  }

  boolean mayPublishFrom(UUID hotelId) {
    return isAdmin || (managedHotelId != null && managedHotelId.equals(hotelId));
  }
}
