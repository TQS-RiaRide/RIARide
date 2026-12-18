import { describe, expect, it } from 'vitest';
import { PAST_MONTHS, reportingMonths } from './reportingMonths';

describe('reportingMonths', () => {
  it('lists the current month and the twelve before it, newest first', () => {
    const months = reportingMonths(new Date('2026-12-18T12:00:00Z'));

    expect(months).toHaveLength(PAST_MONTHS + 1);
    expect(months[0]).toBe('2026-12');
    expect(months[1]).toBe('2026-11');
    expect(months[PAST_MONTHS]).toBe('2025-12');
  });

  it('crosses the year boundary', () => {
    const months = reportingMonths(new Date('2027-01-15T12:00:00Z'));

    expect(months.slice(0, 3)).toEqual(['2027-01', '2026-12', '2026-11']);
  });

  it('counts the month as Vila Ria does at the turn of the month', () => {
    // 23:30 UTC on 30 November is still November in winter (UTC+0), but 1 June 00:30 summer time
    // in Vila Ria (UTC+1) is already June when UTC says 31 May 23:30.
    expect(reportingMonths(new Date('2026-05-31T23:30:00Z'))[0]).toBe('2026-06');
    expect(reportingMonths(new Date('2026-11-30T23:30:00Z'))[0]).toBe('2026-11');
  });
});
