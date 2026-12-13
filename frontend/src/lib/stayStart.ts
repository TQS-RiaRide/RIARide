import { checkInOf } from '../backend/problem';
import { formatDay } from './format';

/** The date a "Stay not started" message names, in the guest's language (BR1, RIA-1141). */
export function stayStartOptions(error: unknown, language: string): { date: string } | undefined {
  const checkIn = checkInOf(error);
  return checkIn ? { date: formatDay(checkIn, language) } : undefined;
}
