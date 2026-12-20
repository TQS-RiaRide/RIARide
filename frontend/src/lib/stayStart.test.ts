import { describe, expect, it } from 'vitest';
import { ProblemError } from '../backend/problem';
import { stayStartOptions } from './stayStart';

const problem = (properties: Record<string, unknown>) =>
  new ProblemError(409, 'Stay not started', null, [], properties);

describe('stayStartOptions', () => {
  it('names the check-in day in the guest language', () => {
    const options = stayStartOptions(problem({ checkIn: '2026-12-05' }), 'en');

    expect(options?.date).toContain('5');
    expect(options?.date).toContain('Dec');
  });

  it('formats the same day differently in Portuguese', () => {
    const en = stayStartOptions(problem({ checkIn: '2026-12-05' }), 'en');
    const pt = stayStartOptions(problem({ checkIn: '2026-12-05' }), 'pt');

    expect(pt?.date).not.toBe(en?.date);
  });

  it.each([{}, { checkIn: 5 }, { checkIn: '05/12/2026' }, { checkIn: '2026-12-5' }])(
    'gives no date for a problem that carries %j',
    (properties) => {
      expect(stayStartOptions(problem(properties), 'en')).toBeUndefined();
    },
  );

  it('gives no date for an error that is not a problem', () => {
    expect(stayStartOptions(new Error('network'), 'en')).toBeUndefined();
    expect(stayStartOptions(undefined, 'en')).toBeUndefined();
  });
});
