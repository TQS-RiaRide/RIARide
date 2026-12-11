package com.riaride.accounts.internal.application;

import java.util.Objects;
import java.util.UUID;

/**
 * Who registers, lists or changes stays: an admin may do so at any hotel of the group, a hotel
 * manager only at the hotel they manage.
 */
public final class StayRegistrar {

  private final boolean admin;
  private final UUID managedHotelId;

  private StayRegistrar(boolean admin, UUID managedHotelId) {
    this.admin = admin;
    this.managedHotelId = managedHotelId;
  }

  /** Returns a registrar who may register stays at any hotel of the group. */
  public static StayRegistrar admin() {
    return new StayRegistrar(true, null);
  }

  /**
   * Returns a registrar who may register stays only at the hotel they manage.
   *
   * @param managedHotelId the managed hotel, or null when the manager's account has no hotel; they
   *     can then register nowhere
   */
  public static StayRegistrar managerOf(UUID managedHotelId) {
    return new StayRegistrar(false, managedHotelId);
  }

  boolean canRegisterAt(UUID hotelId) {
    return admin || Objects.equals(managedHotelId, hotelId);
  }

  boolean isAdmin() {
    return admin;
  }

  // The managed hotel, or null for an admin or a manager whose account has no hotel.
  UUID managedHotelId() {
    return managedHotelId;
  }
}
