import type { KeyboardEvent } from 'react';

const FORWARD_KEYS = ['ArrowRight', 'ArrowDown'];
const BACKWARD_KEYS = ['ArrowLeft', 'ArrowUp'];

/**
 * The radio the arrow keys, Home and End move to (WAI-ARIA radio group), wrapping at the ends and
 * skipping disabled ones; null for any other key or when no radio is enabled.
 */
export function nextRadioIndex(key: string, index: number, enabled: boolean[]): number | null {
  const count = enabled.length;
  const isForward = FORWARD_KEYS.includes(key);
  const isBackward = BACKWARD_KEYS.includes(key);
  if (key === 'Home') return enabled.indexOf(true) === -1 ? null : enabled.indexOf(true);
  if (key === 'End') return enabled.lastIndexOf(true) === -1 ? null : enabled.lastIndexOf(true);
  if (!isForward && !isBackward) return null;
  const step = isForward ? 1 : -1;
  for (let offset = 1; offset <= count; offset += 1) {
    const candidate = (index + step * offset + count * offset) % count;
    if (enabled[candidate]) return candidate;
  }
  return null;
}

/**
 * Key handler for one radio of a group: the arrow keys choose and focus the next radio.
 * `enabled` has one entry per radio, in the order they are drawn.
 */
export function onRadioKeyDown(
  event: KeyboardEvent<HTMLElement>,
  index: number,
  enabled: boolean[],
  choose: (target: number) => void,
): void {
  const target = nextRadioIndex(event.key, index, enabled);
  if (target === null) return;
  event.preventDefault();
  choose(target);
  const radios = event.currentTarget.parentElement?.querySelectorAll('[role="radio"]');
  (radios?.[target] as HTMLElement | undefined)?.focus();
}
