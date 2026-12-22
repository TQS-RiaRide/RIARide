import { describe, expect, it } from 'vitest';
import { NAMESPACES } from './config';
import { resources } from './resources';

// locales.test.ts checks that the languages agree with each other. This checks the other side: a
// text the code asks for by a literal key exists, so a typo or a deleted key is a failing test and
// not the key printed on screen. Keys built at run time (template strings) are not checked.

// The sources as text, without the tests and the declaration files.
const SOURCES = import.meta.glob<string>(
  ['../**/*.{ts,tsx}', '!../**/*.test.{ts,tsx}', '!../**/*.d.ts'],
  { query: '?raw', import: 'default', eager: true },
);

function lookup(tree: unknown, path: string[]): unknown {
  return path.reduce<unknown>(
    (node, part) =>
      node !== null && typeof node === 'object'
        ? (node as Record<string, unknown>)[part]
        : undefined,
    tree,
  );
}

// A key exists as it is, or with a plural suffix (count) or a context suffix (context), as i18next
// resolves it.
function hasKey(tree: unknown, key: string): boolean {
  const path = key.split('.');
  if (lookup(tree, path) !== undefined) return true;
  const container = lookup(tree, path.slice(0, -1));
  const last = path[path.length - 1];
  return (
    container !== null &&
    typeof container === 'object' &&
    Object.keys(container).some((name) => name.startsWith(`${last}_`))
  );
}

describe('translation keys used in the code', () => {
  const namespaces = new Set<string>(NAMESPACES);
  const missing: string[] = [];

  for (const [file, text] of Object.entries(SOURCES)) {
    const declared = [...text.matchAll(/useTranslation\(\s*'([a-zA-Z]+)'/g)].map((m) => m[1]);
    // Only files that use one namespace are unambiguous.
    if (declared.length !== 1 || !namespaces.has(declared[0])) continue;
    const namespace = declared[0] as (typeof NAMESPACES)[number];
    for (const call of text.matchAll(/(?<![\w.])t\(\s*'([a-zA-Z0-9_.]+)'/g)) {
      const key = call[1];
      if (key.includes(':')) continue;
      if (!hasKey(resources.en[namespace], key)) {
        missing.push(`${file.replace(/^\.\.\//, '')}: ${namespace}:${key}`);
      }
    }
  }

  it('exist in the English texts', () => {
    expect(missing).toEqual([]);
  });
});
