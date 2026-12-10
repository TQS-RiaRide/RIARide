package com.riaride.fleet;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

/**
 * Public API of the fleet module for the backoffice module's suggested routes (RIA-115, RIA-116).
 *
 * <p>Reads without locking: the bike count is what a guest would see now.
 */
public interface HubLookup {

  /**
   * Returns the hubs with these ids; an id that names no hub is left out, and the order is not
   * defined.
   */
  List<HubInfo> find(Collection<UUID> hubIds);
}
