import { expect, test } from '@playwright/test';
import { resetAccount, tokenFor } from '../support/api';
import { ADMIN, NEWCOMER, OPERATOR } from '../support/env';
import { expectNoSeriousAccessibilityViolations, logIn, submitLogIn } from '../support/pages';

// RIA-113: the admin gives a role in the web UI, and the user sees the new menu after logging in
// again (a role change counts at the next login, when Keycloak issues a token with it), and an
// account the admin deactivates cannot log in. The self-lockout rule is covered by unit,
// integration and Cucumber tests.
const STORY = { type: 'requirements', description: 'RIA-113' };

test.describe('Manage accounts and roles @RIA-113', { annotation: STORY }, () => {
  test.beforeEach(async () => {
    await resetAccount(await tokenFor(ADMIN), NEWCOMER, []);
  });

  test.afterEach(async () => {
    await resetAccount(await tokenFor(ADMIN), NEWCOMER, []);
  });

  test('the admin gives the technician role and the user sees the new menu after logging in again', async ({
    browser,
  }) => {
    const newcomer = await browser.newPage();
    await submitLogIn(newcomer, NEWCOMER);
    await expect(newcomer.getByText('Your account has no role yet')).toBeVisible();
    await newcomer.getByRole('button', { name: 'Log out' }).click();
    await expect(newcomer.getByRole('button', { name: 'Log in', exact: true })).toBeVisible();

    const admin = await browser.newPage();
    await logIn(admin, ADMIN);
    await admin.getByRole('link', { name: 'Accounts and roles' }).click();
    await admin.getByRole('searchbox', { name: 'Search accounts' }).fill(NEWCOMER);
    const row = admin.getByRole('row').filter({ hasText: NEWCOMER });
    await expect(row).toHaveCount(1);
    // The box shows the roles Keycloak holds, so it is ticked once the platform has saved the role:
    // click, not check(), which expects the state to change at once.
    await row.getByRole('checkbox', { name: 'Technician' }).click();
    await expect(admin.getByText('Roles of Bruno Costa saved.', { exact: false })).toBeVisible();
    await expect(row.getByRole('checkbox', { name: 'Technician' })).toBeChecked();

    await logIn(newcomer, NEWCOMER);
    const menu = newcomer.getByRole('navigation', { name: 'Workspaces' });
    await expect(menu.getByRole('link', { name: 'Maintenance tickets' })).toBeVisible();
    await menu.getByRole('link', { name: 'Maintenance tickets' }).click();
    await expect(newcomer.getByRole('region', { name: 'My open tickets' })).toBeVisible();
  });

  test('an account deactivated by the admin cannot log in', async ({ page, browser }) => {
    await logIn(page, ADMIN);
    await page.getByRole('link', { name: 'Accounts and roles' }).click();
    await page.getByRole('searchbox', { name: 'Search accounts' }).fill(NEWCOMER);
    const row = page.getByRole('row').filter({ hasText: NEWCOMER });
    await expect(row).toHaveCount(1);

    await row.getByRole('button', { name: 'Deactivate' }).click();
    await row.getByRole('button', { name: 'Confirm deactivation' }).click();

    await expect(page.getByText('Bruno Costa can no longer log in.')).toBeVisible();
    await expect(row.getByText('Deactivated')).toBeVisible();
    const newcomer = await browser.newPage();
    await submitLogIn(newcomer, NEWCOMER);
    // Keycloak refuses on its own page; waiting for its alert rules out a late redirect.
    await expect(newcomer.getByRole('alert')).toBeVisible();
    await expect(newcomer).toHaveURL(/\/realms\/riaride\//);
    await expect(newcomer.getByRole('navigation', { name: /^(Workspaces|Main)$/ })).toHaveCount(0);
    await newcomer.close();
  });

  test('an operator has no access to the accounts screen', async ({ page }) => {
    await logIn(page, OPERATOR);

    await expect(page.getByRole('link', { name: 'Accounts and roles' })).toHaveCount(0);
  });

  test('the accounts screen has no serious accessibility violation, in English and Portuguese', async ({
    page,
  }) => {
    await logIn(page, ADMIN);
    await page.getByRole('link', { name: 'Accounts and roles' }).click();
    await expect(page.getByRole('table', { name: 'Accounts' })).toBeVisible();
    await page.getByLabel('Search accounts').fill(NEWCOMER);
    await expect(page.getByRole('row').filter({ hasText: NEWCOMER })).toHaveCount(1);

    await expectNoSeriousAccessibilityViolations(page);

    await page.getByLabel('Language').selectOption('pt');
    await expect(page.getByRole('table', { name: 'Contas' })).toBeVisible();
    await expectNoSeriousAccessibilityViolations(page);
  });
});
