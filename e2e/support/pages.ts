import AxeBuilder from '@axe-core/playwright';
import { expect, type Locator, type Page } from '@playwright/test';
import { readFileSync } from 'node:fs';
import { devUserPassword } from './env';
import type { TestData } from './global-setup';

export function testData(): TestData {
  return JSON.parse(readFileSync('.auth/data.json', 'utf8')) as TestData;
}

// Fills in the real Keycloak login page, as a person would, without waiting for the app: for a
// login that may be refused (RIA-113, a deactivated account).
export async function submitLogIn(
  page: Page,
  username: string,
  password = devUserPassword(),
): Promise<void> {
  await page.goto('/');
  await page.getByRole('button', { name: 'Log in', exact: true }).click();
  await fillKeycloakLogin(page, username, password);
}

// Logs in through the real Keycloak page, as a person would.
export async function logIn(
  page: Page,
  username: string,
  password = devUserPassword(),
): Promise<void> {
  await submitLogIn(page, username, password);
  // Staff land on their workspaces; a guest on the guest tabs ("Main").
  await expect(page.getByRole('navigation', { name: /^(Workspaces|Main)$/ })).toBeVisible();
}

// QA Manual 5.4 (T8): no serious or critical WCAG 2.1 AA violation on a core page.
export async function expectNoSeriousAccessibilityViolations(page: Page): Promise<void> {
  // The page at rest: no hover state left by the last click.
  await page.mouse.move(0, 0);
  await waitForFiniteAnimations(page);
  const results = await new AxeBuilder({ page })
    .withTags(['wcag2a', 'wcag2aa', 'wcag21a', 'wcag21aa'])
    .analyze();
  const serious = results.violations.filter(
    (violation) => violation.impact === 'serious' || violation.impact === 'critical',
  );
  // Each violation names the elements it fails on, so a red run says where to look.
  expect(
    serious.map(
      (violation) =>
        `${violation.id}: ${violation.help} on ${violation.nodes
          .slice(0, 3)
          .map(
            (node) =>
              `${node.target.join(' ')} (${node.failureSummary?.split('\n')[1]?.trim() ?? ''})`,
          )
          .join('; ')}`,
    ),
  ).toEqual([]);
}

// The RiaRide login theme on Keycloak's page (frontend/src/locales/en/login.json).
export async function fillKeycloakLogin(
  page: Page,
  username: string,
  password: string,
): Promise<void> {
  await page.getByLabel('Email or username').fill(username);
  await page.getByLabel('Password', { exact: true }).fill(password);
  await page.getByRole('button', { name: 'Log in', exact: true }).click();
}

/** Switches the UI language with the language picker every page has. */
export async function switchLanguage(page: Page, language: 'en' | 'pt'): Promise<void> {
  await page.getByLabel(/^(Language|Língua)$/).selectOption(language);
  await expect(page.locator('html')).toHaveAttribute('lang', new RegExp(`^${language}`));
}

// A translation key shown instead of its text looks like "namespace.some.key" or "some.key".
const RAW_KEY = /\b[a-z]+(?:\.[a-zA-Z_]+){1,}\b/;
// A key that starts with one of the app's namespaces (frontend/src/locales/<language>/) is never
// real text, so it is looked for in the whole page, lines with digits, emails or links included.
const NAMESPACED_KEY =
  /\b(?:admin|auth|command|common|fleet|guest|health|hotel|landing|login|maintenance|shell|ui|workspaces)\.[a-zA-Z_]+(?:\.[a-zA-Z_]+)*\b/;

/** RIA-119: no visible text is a raw translation key. */
export async function expectNoRawTranslationKeys(page: Page): Promise<void> {
  const text = await page.locator('body').innerText();
  const suspects = text
    .split('\n')
    .map((line) => line.trim())
    .filter(
      (line) => NAMESPACED_KEY.test(line) || (RAW_KEY.test(line) && !/@|\d|https?:/.test(line)),
    );
  expect(suspects).toEqual([]);
}

// Axe reads the colours of the frame it runs in, so a colour transition still running (the
// sidebar link that just became active, for one) reads as a contrast failure that no one sees
// once it settles. Waits for every finite animation and transition that is running; endless and
// paused ones never finish, so waiting for them would hang until the test times out.
async function waitForFiniteAnimations(page: Page): Promise<void> {
  await page.evaluate(() =>
    Promise.all(
      document
        .getAnimations()
        .filter(
          (animation) =>
            animation.playState === 'running' &&
            animation.effect?.getComputedTiming().endTime !== Infinity,
        )
        .map((animation) => animation.finished.catch(() => undefined)),
    ),
  );
}

/**
 * The row of the open tickets list that names the code, paging forward until it is found. The list
 * pages by deadline, and other tests and runs leave older open tickets before a new one.
 */
export async function pageListing(list: Locator, code: string): Promise<Locator> {
  // Scoped to the list's region: the closed-tickets list on the same page has its own "Next page".
  const next = list.getByRole('button', { name: 'Next page' });
  // The list is busy until the platform answers; only then can a missing row be told apart.
  await expect(list.getByRole('list')).toHaveAttribute('aria-busy', 'false');
  for (;;) {
    const row = list.getByRole('listitem').filter({ hasText: code });
    if ((await row.count()) > 0) return row;
    if ((await next.count()) === 0 || (await next.isDisabled())) {
      throw new Error(`${code} is not on any page of the ticket list`);
    }
    await next.click();
  }
}
