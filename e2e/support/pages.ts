import AxeBuilder from '@axe-core/playwright';
import { expect, type Page } from '@playwright/test';
import { readFileSync } from 'node:fs';
import { devUserPassword } from './env';
import type { TestData } from './global-setup';

export function testData(): TestData {
  return JSON.parse(readFileSync('.auth/data.json', 'utf8')) as TestData;
}

// Fills in the real Keycloak login page, as a person would.
export async function submitLogIn(page: Page, username: string): Promise<void> {
  await page.goto('/');
  await page.getByRole('button', { name: 'Log in', exact: true }).click();
  await page.getByLabel('Email or username').fill(username);
  await page.getByLabel('Password', { exact: true }).fill(devUserPassword());
  await page.getByRole('button', { name: 'Log in', exact: true }).click();
}

// Logs in a user with a role. Staff land on their workspaces; a guest on the guest tabs ("Main").
export async function logIn(page: Page, username: string): Promise<void> {
  await submitLogIn(page, username);
  await expect(page.getByRole('navigation', { name: /^(Workspaces|Main)$/ })).toBeVisible();
}

// QA Manual 5.4 (T8): no serious or critical WCAG 2.1 AA violation on a core page.
export async function expectNoSeriousAccessibilityViolations(page: Page): Promise<void> {
  await waitForFiniteAnimations(page);
  const results = await new AxeBuilder({ page })
    .withTags(['wcag2a', 'wcag2aa', 'wcag21a', 'wcag21aa'])
    .analyze();
  const serious = results.violations.filter(
    (violation) => violation.impact === 'serious' || violation.impact === 'critical',
  );
  expect(serious.map((violation) => `${violation.id}: ${violation.help}`)).toEqual([]);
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
