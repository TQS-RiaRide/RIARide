package com.riaride.passes.internal.application;

import java.util.UUID;

/**
 * Who is asking to read or change a hotel's allowed vehicle types (RIA-3823, BR14): an admin may
 * manage every hotel, and a hotel manager only their own hotel.
 */
public final class HotelRuleEditor {

  private final boolean isAdmin;
  private final UUID hotelId;

  private HotelRuleEditor(boolean isAdmin, UUID hotelId) {
    this.isAdmin = isAdmin;
    this.hotelId = hotelId;
  }

  /** Returns an editor with admin privileges over every hotel. */
  public static HotelRuleEditor admin() {
    return new HotelRuleEditor(true, null);
  }

  /** Returns a hotel manager editor scoped to the given hotel (may be null if claim is missing). */
  public static HotelRuleEditor managerOf(UUID hotelId) {
    return new HotelRuleEditor(false, hotelId);
  }

  /** Tells whether this editor can view or edit rules for the given hotel. */
  public boolean canEdit(UUID targetHotelId) {
    return isAdmin || (hotelId != null && hotelId.equals(targetHotelId));
  }
}
