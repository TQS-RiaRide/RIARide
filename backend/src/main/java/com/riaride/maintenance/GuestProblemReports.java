package com.riaride.maintenance;

import java.util.UUID;

/** Public API of the maintenance module for a guest's report of a problem with a bike (RIA-133). */
public interface GuestProblemReports {

  /**
   * Opens a maintenance ticket for the bike on behalf of the guest who rides or just returned it.
   *
   * <p>The caller decides that the guest may report this bike; the bike leaves service, or is
   * flagged until its trip ends, as for any ticket.
   *
   * @param vehicleCode the bike's code
   * @param description what is wrong, 1 to 500 characters once stripped
   * @return the id of the new ticket
   */
  UUID reportByGuest(String vehicleCode, String description);
}
