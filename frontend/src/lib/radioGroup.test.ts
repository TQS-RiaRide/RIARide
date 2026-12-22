import { describe, expect, it } from 'vitest';
import { nextRadioIndex } from './radioGroup';

describe('nextRadioIndex', () => {
  const enabled = [true, true, false, true];

  it('moves forward and back with the arrow keys, wrapping at the ends', () => {
    expect(nextRadioIndex('ArrowDown', 0, enabled)).toBe(1);
    expect(nextRadioIndex('ArrowRight', 1, enabled)).toBe(3);
    expect(nextRadioIndex('ArrowDown', 3, enabled)).toBe(0);
    expect(nextRadioIndex('ArrowUp', 0, enabled)).toBe(3);
    expect(nextRadioIndex('ArrowLeft', 3, enabled)).toBe(1);
  });

  it('skips disabled options and jumps to the first and last enabled with Home and End', () => {
    expect(nextRadioIndex('Home', 3, [false, true, true, true])).toBe(1);
    expect(nextRadioIndex('End', 0, [true, true, true, false])).toBe(2);
  });

  it('ignores other keys and groups with nothing enabled', () => {
    expect(nextRadioIndex('a', 0, enabled)).toBeNull();
    expect(nextRadioIndex('ArrowDown', 0, [false, false])).toBeNull();
  });
});
