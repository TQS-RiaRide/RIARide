import type { Stay } from '../../backend/types';

export type StayChange = 'checkOut' | 'cancel';

/**
 * What the hotel can still do with a stay (RIA-1147): cancel it before its check-in day, or check
 * the guest out while today is before the check-out day. Dates are "YYYY-MM-DD", which sort as text.
 */
export function stayChangeFor(stay: Stay, today: string): StayChange | null {
  if (stay.status !== 'ACTIVE') return null;
  if (today < stay.checkIn) return 'cancel';
  return today < stay.checkOut ? 'checkOut' : null;
}
