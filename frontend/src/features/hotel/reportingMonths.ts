import { VILA_RIA_TIME_ZONE } from '../../lib/format';

// The months the service indicators can be read for (RIA-1151), as Vila Ria counts them.

/** How many months before the current one are offered. */
export const PAST_MONTHS = 12;

/** The current month and the ones before it, newest first, as "YYYY-MM". */
export function reportingMonths(now: Date): string[] {
  const parts = new Intl.DateTimeFormat('en-GB', {
    year: 'numeric',
    month: 'numeric',
    timeZone: VILA_RIA_TIME_ZONE,
  }).formatToParts(now);
  const part = (type: 'year' | 'month') => Number(parts.find((p) => p.type === type)?.value);
  const year = part('year');
  const month = part('month');
  return Array.from({ length: PAST_MONTHS + 1 }, (_, back) =>
    new Date(Date.UTC(year, month - 1 - back, 1)).toISOString().slice(0, 7),
  );
}
