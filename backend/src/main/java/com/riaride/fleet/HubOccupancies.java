package com.riaride.fleet;

import java.util.List;

// Public API of the fleet module for the maintenance module's fleet dashboard (RIA-120).
// Reads without locking: the bike count is what a guest would see now.
public interface HubOccupancies {

  // Every hub, by name.
  List<HubOccupancyView> all();
}
