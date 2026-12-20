import { describe, expect, it } from 'vitest';
import type { Stay } from '../../backend/types';
import { stayChangeFor } from './stayChange';

const stay = (overrides: Partial<Stay> = {}): Stay => ({
  id: 's1',
  hotelId: 'h1',
  guestName: 'Rita Almeida',
  stayCode: 'ABCD2345',
  checkIn: '2026-12-05',
  checkOut: '2026-12-08',
  status: 'ACTIVE',
  ...overrides,
});

describe('stayChangeFor', () => {
  it('offers to cancel the day before check-in', () => {
    expect(stayChangeFor(stay(), '2026-12-04')).toBe('cancel');
  });

  it('offers a check-out on the check-in day itself', () => {
    expect(stayChangeFor(stay(), '2026-12-05')).toBe('checkOut');
  });

  it('offers a check-out the day before the check-out day', () => {
    expect(stayChangeFor(stay(), '2026-12-07')).toBe('checkOut');
  });

  it('offers nothing on the check-out day or after it', () => {
    expect(stayChangeFor(stay(), '2026-12-08')).toBeNull();
    expect(stayChangeFor(stay(), '2026-12-09')).toBeNull();
  });

  it('offers nothing for a stay that is not active', () => {
    expect(stayChangeFor(stay({ status: 'CHECKED_OUT' }), '2026-12-06')).toBeNull();
    expect(stayChangeFor(stay({ status: 'CANCELLED' }), '2026-12-01')).toBeNull();
  });

  it('compares dates across a month and year boundary', () => {
    const s = stay({ checkIn: '2026-12-30', checkOut: '2027-01-02' });
    expect(stayChangeFor(s, '2026-12-29')).toBe('cancel');
    expect(stayChangeFor(s, '2027-01-01')).toBe('checkOut');
    expect(stayChangeFor(s, '2027-01-02')).toBeNull();
  });
});
