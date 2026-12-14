import type { DashboardHub } from '../../backend/types';

export interface Redistribution {
  from: DashboardHub;
  to: DashboardHub;
  bikes: number;
}

/**
 * Suggests moving bikes from the fullest hub to the emptiest one, until both are at the group's
 * average share of their capacity. Null when there is nothing worth moving.
 */
export function suggestRedistribution(hubs: readonly DashboardHub[]): Redistribution | null {
  const usable = hubs.filter((hub) => hub.capacity > 0);
  if (usable.length < 2) return null;
  const share = (hub: DashboardHub) => hub.dockedBikes / hub.capacity;
  const sorted = [...usable].sort((a, b) => share(b) - share(a));
  const from = sorted[0];
  const to = sorted[sorted.length - 1];
  if (from.occupancy !== 'FULL' && to.occupancy !== 'ALMOST_EMPTY') return null;

  const docked = usable.reduce((sum, hub) => sum + hub.dockedBikes, 0);
  const capacity = usable.reduce((sum, hub) => sum + hub.capacity, 0);
  const target = docked / capacity;
  const surplus = Math.floor(from.dockedBikes - target * from.capacity);
  const deficit = Math.floor(target * to.capacity - to.dockedBikes);
  const bikes = Math.min(surplus, deficit, to.freeSlots);
  return bikes > 0 ? { from, to, bikes } : null;
}
