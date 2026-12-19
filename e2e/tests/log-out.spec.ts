import { expect, test } from '@playwright/test';
import { OPERATOR } from '../support/env';
import { expectNoSeriousAccessibilityViolations, logIn } from '../support/pages';

// RIA-86: logging out ends the Keycloak session and brings the user back to the app's landing
// page. Keycloak refuses a post-logout address the client does not list, so this also checks the
// realm's post.logout.redirect.uris against the address the app sends. The log-in page itself is
// the RiaRide theme on Keycloak's page, which every user goes through, so it gets axe in both
// languages too (RIA-129, T8).
const STORY = { type: 'requirements', description: 'RIA-86' };

test.describe('Log out @RIA-86', { annotation: STORY }, () => {
  test('the user logs out and is back on the landing page, logged out', async ({ page }) => {
    await logIn(page, OPERATOR);

    await page.getByRole('button', { name: 'Log out' }).click();

    await expect(page.getByRole('button', { name: 'Log in', exact: true })).toBeVisible();
    await expect(page).toHaveURL('/');
    await expect(page.getByRole('navigation', { name: 'Workspaces' })).toHaveCount(0);

    const authKeys = await page.evaluate(() => {
      const pattern = /(^kc-|oidc|token|keycloak)/i;
      const local = Object.keys(window.localStorage).filter((k) => pattern.test(k));
      const session = Object.keys(window.sessionStorage).filter((k) => pattern.test(k));
      return { local, session };
    });
    expect(authKeys).toEqual({ local: [], session: [] });
  });

  test('the log-in page shows an error for wrong credentials and stays accessible', async ({
    page,
  }) => {
    await page.goto('/');
    await page.getByRole('button', { name: 'Log in', exact: true }).click();
    await expect(page.getByRole('heading', { level: 1, name: 'Log in' })).toBeVisible();

    await page.getByLabel(/Email|Username/i).fill(OPERATOR);
    await page.getByLabel(/Password/i).fill('wrong-synthetic-password');
    await page.getByRole('button', { name: 'Log in' }).click();

    await expect(page.getByRole('alert')).toBeVisible();
    await expectNoSeriousAccessibilityViolations(page);
  });

  test('the log-in page has no serious accessibility violation, in English and Portuguese', async ({
    page,
  }) => {
    await page.goto('/');
    await page.getByRole('button', { name: 'Log in', exact: true }).click();
    await expect(page.getByRole('heading', { level: 1, name: 'Log in' })).toBeVisible();
    await expectNoSeriousAccessibilityViolations(page);

    // Keycloak reloads its page in the chosen language (kc_locale).
    await page.getByLabel(/^(Language|Língua)$/).selectOption('pt');
    await expect(page.getByRole('heading', { level: 1, name: 'Entrar' })).toBeVisible();
    await expectNoSeriousAccessibilityViolations(page);
  });
});
