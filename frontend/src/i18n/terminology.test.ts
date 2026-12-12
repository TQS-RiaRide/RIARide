import { describe, expect, it } from 'vitest';
import { resources } from './resources';

function texts(tree: object): string[] {
  return Object.values(tree).flatMap((value: unknown) =>
    typeof value === 'string' ? [value] : texts(value as object),
  );
}

// Found in the I3 keyboard-only session (RIA-142): the landing page told guests about an
// "estação" and the guest pages about a "hub". Guests read one word; staff pages keep "hub".
describe('Portuguese guest wording', () => {
  it.each(['guest', 'landing'] as const)(
    'calls a hub an "estação" in the %s texts',
    (namespace) => {
      const withHub = texts(resources.pt[namespace])
        .map((text) => text.replace(/\{\{[^}]+\}\}/g, ''))
        .filter((text) => /\bhubs?\b/i.test(text));

      expect(withHub).toEqual([]);
    },
  );
});
