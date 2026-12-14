package com.riaride.fleet;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

/**
 * Public API of the fleet module for the backoffice module's suggested routes (RIA-115, RIA-116).
 *
 * <p>{@link #find} reads without locking: the bike count is what a guest would see now.
 */
public interface HubLookup {

  /**
   * Returns the hubs with these ids; an id that names no hub is left out, and the order is not
   * defined.
   */
  List<HubInfo> find(Collection<UUID> hubIds);

  /**
   * As {@link #find}, and keeps the hubs from being removed until the caller's transaction ends
   * (RIA-1149). For a route being published or changed, which must not end up through a removed
   * hub.
   */
  List<HubInfo> findAndLock(Collection<UUID> hubIds);
}
