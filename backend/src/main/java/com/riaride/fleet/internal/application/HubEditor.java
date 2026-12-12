package com.riaride.fleet.internal.application;

import com.riaride.fleet.internal.domain.Hub;
import com.riaride.fleet.internal.domain.HubKind;
import java.util.Objects;
import java.util.UUID;

/**
 * Who changes a hub's capacity (RIA-96).
 *
 * <p>An admin changes any hub; a hotel manager changes the hubs of the hotel they manage and the
 * tourist spots, which belong to no hotel of the group.
 */
public final class HubEditor {

  private final boolean admin;
  private final UUID managedHotelId;

  private HubEditor(boolean admin, UUID managedHotelId) {
    this.admin = admin;
    this.managedHotelId = managedHotelId;
  }

  /** Returns an editor who may change any hub. */
  public static HubEditor admin() {
    return new HubEditor(true, null);
  }

  /**
   * Returns an editor who may change the hubs of the given hotel and the tourist spots.
   *
   * @param managedHotelId the hotel the manager manages; may be null when the manager's account has
   *     no hotel, and they can then change only the tourist spots
   */
  public static HubEditor managerOf(UUID managedHotelId) {
    return new HubEditor(false, managedHotelId);
  }

  boolean canEdit(Hub hub) {
    return admin
        || hub.getKind() == HubKind.TOURIST_SPOT
        || managedHotelId != null && Objects.equals(managedHotelId, hub.getHotelId());
  }
}
