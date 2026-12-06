package com.riaride.backoffice.internal.application;

import java.util.Objects;
import java.util.UUID;

// Whose KPIs a caller sees (RIA-122): an admin sees every hotel; a hotel manager, the hotel they
// manage, or none when their account has no hotel.
public final class KpiViewer {

  private final boolean admin;
  private final UUID managedHotelId;

  private KpiViewer(boolean admin, UUID managedHotelId) {
    this.admin = admin;
    this.managedHotelId = managedHotelId;
  }

  public static KpiViewer admin() {
    return new KpiViewer(true, null);
  }

  public static KpiViewer managerOf(UUID managedHotelId) {
    return new KpiViewer(false, managedHotelId);
  }

  boolean canSee(UUID hotelId) {
    return admin || managedHotelId != null && Objects.equals(managedHotelId, hotelId);
  }
}
