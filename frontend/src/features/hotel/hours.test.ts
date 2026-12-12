import { describe, expect, it } from 'vitest';
import { minutesAsHours, parseHoursToMinutes } from './hours';

describe('parseHoursToMinutes', () => {
  it.each([
    ['2', 120],
    ['1.5', 90],
    ['1,5', 90],
    [' 0.25 ', 15],
    ['24', 1440],
  ])('reads %o as %i minutes', (text, minutes) => {
    expect(parseHoursToMinutes(text)).toBe(minutes);
  });

  it.each(['0.2', '24.5', '25', 'two', '', '-1', '1.333'])('refuses %o', (text) => {
    expect(parseHoursToMinutes(text)).toBeNull();
  });
});

describe('minutesAsHours', () => {
  it('writes whole and decimal hours in the language of the user', () => {
    expect(minutesAsHours(180, 'en')).toBe('3');
    expect(minutesAsHours(90, 'en')).toBe('1.5');
    expect(minutesAsHours(90, 'pt')).toBe('1,5');
  });
});
