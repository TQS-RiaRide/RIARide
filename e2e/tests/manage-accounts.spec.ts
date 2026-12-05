import { expect, test, type Page } from '@playwright/test';
import { tokenFor } from '../support/api';
import { ADMIN, MANAGER_PRAIA, OPERATOR } from '../support/env';
import { HOTELS, guestWithStay, type Guest } from '../support/guests';
import { expectNoSeriousAccessibilityViolations, fillKeycloakLogin, logIn } from '../support/pages';

// RIA-113: the admin manages accounts and roles in the web UI. Acceptance criteria (Jira):
// "Given a user without the technician role, when the admin gives them that role, then the user
// can see the ticket list" and "Given an account deactivated by the admin, when the user tries to
// log in, then the login is refused." The story's UI text is not written yet, so the controls are
// found by the role names of frontend/src/locales/en/shell.json ("Technician") and by the user's
// email; adjust the names when the story lands, not the behaviour. The accounts are throwaway
// guests of this run. The "requirements" annotation links each result to the story in Xray.
const STORY = { type: 'requirements', description: 'RIA-113' };

async function openAccount(page: Page, email: string) {
  await logIn(page, ADMIN);
  await page.getByRole('link', { name: 'Accounts and roles' }).click();
  await expect(page.getByRole('heading', { level: 1, name: 'Accounts and roles' })).toBeVisible();
  await page.getByRole('searchbox').fill(email);
  const account = page
    .getByRole('row', { name: new RegExp(email) })
    .or(page.getByRole('listitem').filter({ hasText: email }));
  await expect(account).toBeVisible();
  return account;
}

test.describe('Manage accounts and roles @RIA-113', { annotation: STORY }, () => {
  let guest: Guest;

  test.beforeEach(async () => {
    guest = await guestWithStay(await tokenFor(MANAGER_PRAIA), HOTELS.praia.id);
  });

  test('a user given the technician role sees the ticket list after logging in again', async ({
    page,
    browser,
  }) => {
    const account = await openAccount(page, guest.email);

    await account.getByRole('checkbox', { name: /Technician/ }).check();

    await expect(account.getByRole('checkbox', { name: /Technician/ })).toBeChecked();
    const context = await browser.newContext();
    const userPage = await context.newPage();
    await logIn(userPage, guest.email, guest.password);
    await expect(userPage.getByRole('link', { name: 'Maintenance tickets' })).toBeVisible();
    await context.close();
  });

  test('an account deactivated by the admin cannot log in', async ({ page, browser }) => {
    const account = await openAccount(page, guest.email);

    await account.getByRole('button', { name: /Deactivate/ }).click();
    await expect(account).toContainText(/deactivated|disabled/i);

    const context = await browser.newContext();
    const userPage = await context.newPage();
    await userPage.goto('/');
    await userPage.getByRole('button', { name: 'Log in', exact: true }).click();
    await fillKeycloakLogin(userPage, guest.email, guest.password);

    // Keycloak answers on its own page with an error; waiting for it rules out a late redirect.
    await expect(userPage.getByRole('alert')).toBeVisible();
    await expect(userPage).toHaveURL(/\/realms\/riaride\//);
    await expect(userPage.getByRole('navigation', { name: 'Main' })).toHaveCount(0);
    await context.close();
  });

  test('an operator cannot open the account administration', async ({ page }) => {
    await logIn(page, OPERATOR);

    await expect(page.getByRole('link', { name: 'Accounts and roles' })).toHaveCount(0);
  });

  test('the account administration has no serious accessibility violation', async ({ page }) => {
    await openAccount(page, guest.email);

    await expectNoSeriousAccessibilityViolations(page);
  });
});
