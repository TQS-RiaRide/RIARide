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
