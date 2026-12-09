import { act, fireEvent, screen, within } from '@testing-library/react';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import i18n from '../../i18n';
import en from '../../locales/en/landing.json';
import pt from '../../locales/pt/landing.json';
import { renderApp } from '../../testing/renderApp';
import { requirement } from '../../test/xray';

// RIA-119: a guest on the home page chooses English and every text is shown in English. The
// translation files having the same keys is covered by locales.test.ts; this covers the screen.

async function chooseLanguage(label: string, language: string) {
  await act(async () => {
    fireEvent.change(screen.getByLabelText(label), { target: { value: language } });
    await new Promise((resolve) => setTimeout(resolve, 0));
  });
}

// What a guest reads on the home page, before the language is applied.
const TEXTS = [
  'title',
  'lead',
  'signUp',
  'haveAccount',
  'fine',
  'facts.code.title',
  'facts.hubs.title',
  'facts.hubs.body',
  'staff',
  'staffLink',
] as const;

function textOf(tree: typeof en, path: (typeof TEXTS)[number]): string {
  return path
    .split('.')
    .reduce<unknown>((node, key) => (node as Record<string, unknown>)[key], tree) as string;
}

describe('Landing in two languages', () => {
  requirement('RIA-119');

  beforeEach(async () => {
    await i18n.changeLanguage('pt');
  });

  afterEach(async () => {
    vi.unstubAllGlobals();
    window.localStorage.clear();
    await i18n.changeLanguage('en');
  });

  it('shows every text in English once the guest chooses English', async () => {
    await renderApp({ path: '/' });
    expect(
      screen.getByRole('heading', { level: 1, name: textOf(pt, 'title') }),
    ).toBeInTheDocument();

    await chooseLanguage('Língua', 'en');

    expect(
      screen.getByRole('heading', { level: 1, name: textOf(en, 'title') }),
    ).toBeInTheDocument();
    const page = document.body;
    for (const path of TEXTS) {
      expect(within(page).getAllByText(textOf(en, path), { exact: false }).length).toBeGreaterThan(
        0,
      );
      expect(page).not.toHaveTextContent(textOf(pt, path));
    }
    expect(document.documentElement.lang).toBe('en');
  });

  it('shows no translation key on the page in either language', async () => {
    await renderApp({ path: '/' });
    const keyLike = /\b(?:landing|auth|common|ui|facts)\.[a-zA-Z]+/;

    expect(document.body.textContent).not.toMatch(keyLike);
    await chooseLanguage('Língua', 'en');
    expect(document.body.textContent).not.toMatch(keyLike);
  });

  it('remembers the choice for the next visit', async () => {
    await renderApp({ path: '/' });

    await chooseLanguage('Língua', 'en');

    expect(window.localStorage.getItem('riaride.language')).toBe('en');
  });
});
