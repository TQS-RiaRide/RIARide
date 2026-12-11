package com.riaride.fleet;

/** How full a hub is (RIA-120): no free slot, at most 20 % of the capacity docked, or neither. */
public enum HubOccupancyLevel {
  FULL,
  ALMOST_EMPTY,
  NORMAL
}
