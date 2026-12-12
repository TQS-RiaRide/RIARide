import { describe, expect, it } from 'vitest';
import type { DashboardHub, OccupancyLevel } from '../../backend/types';
import { suggestRedistribution } from './occupancy';

function hub(id: string, capacity: number, dockedBikes: number, freeSlots?: number): DashboardHub {
  const free = freeSlots ?? Math.max(capacity - dockedBikes, 0);
  let occupancy: OccupancyLevel = 'NORMAL';
  if (capacity > 0 && free === 0) occupancy = 'FULL';
  else if (capacity > 0 && dockedBikes / capacity <= 0.2) occupancy = 'ALMOST_EMPTY';
  return { id, name: `Hub ${id}`, hotel: null, capacity, dockedBikes, freeSlots: free, occupancy };
}

describe('suggestRedistribution', () => {
  it('suggests nothing with fewer than two hubs with capacity', () => {
    expect(suggestRedistribution([hub('a', 10, 10), hub('b', 0, 0)])).toBeNull();
    expect(suggestRedistribution([])).toBeNull();
  });

  it('suggests nothing when no hub is full or almost empty', () => {
    expect(suggestRedistribution([hub('a', 10, 6), hub('b', 10, 4)])).toBeNull();
  });

  it('moves bikes from the fullest hub to the emptiest until both reach the average share', () => {
    const full = hub('full', 10, 10);
    const empty = hub('empty', 10, 0);

    const suggestion = suggestRedistribution([hub('mid', 10, 5), full, empty]);

    expect(suggestion).toEqual({ from: full, to: empty, bikes: 5 });
  });

  it('never moves more bikes than the emptiest hub has free slots', () => {
    const full = hub('full', 10, 10);
    const low = hub('low', 10, 1, 2);

    expect(suggestRedistribution([full, low])?.bikes).toBe(2);
  });

  it('suggests nothing when the rounded number of bikes to move is zero', () => {
    // Shares 1.0 and 0.75: the target is 0.8 of 5 and 4 slots, so nothing whole to move.
    expect(suggestRedistribution([hub('a', 1, 1), hub('b', 4, 3)])).toBeNull();
  });
});
