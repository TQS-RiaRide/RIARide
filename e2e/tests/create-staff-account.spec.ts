import { expect, test } from '@playwright/test';
import { call, tokenFor } from '../support/api';
import { ADMIN, OPERATOR } from '../support/env';
import {
  expectNoSeriousAccessibilityViolations,
  logIn,
  submitLogIn,
  switchLanguage,
} from '../support/pages';

// RIA-1148: the admin creates a technician account in the web UI, and the new user logs in with
// the temporary password shown once, has to choose their own, and gets the technician's menu.
// The account is deactivated at the end: the platform deletes no account.
const STORY = { type: 'requirements', description: 'RIA-1148' };

test.describe('Create staff accounts @RIA-1148', { annotation: STORY }, () => {
  const email = `e2e-technician-${Date.now()}@example.test`;

  test.afterEach(async () => {
    const admin = await tokenFor(ADMIN);
    const query = new URLSearchParams({ search: email });
    const found = (await call(admin, 'GET', `/api/v1/admin/accounts?${query}`)) as { id: string }[];
    for (const account of found) {
      await call(admin, 'PUT', `/api/v1/admin/accounts/${account.id}/status`, { active: false });
    }
  });

  test('a new technician chooses a password at first login and sees their tickets', async ({
    page,
    browser,
  }) => {
    await logIn(page, ADMIN);
    await page.getByRole('link', { name: 'Accounts and roles' }).click();
    await page.getByRole('button', { name: 'New account' }).click();
    const sheet = page.getByRole('dialog', { name: 'New account' });
    await sheet.getByLabel('First name').fill('Nuno');
    await sheet.getByLabel('Last name').fill('Faria');
    await sheet.getByLabel('Email').fill(email);
    await sheet.getByLabel('Role').selectOption('TECHNICIAN');
    await sheet.getByRole('button', { name: 'Create account' }).click();
    const password = (await sheet.getByTestId('temporary-password').innerText()).trim();
    await sheet.getByRole('button', { name: 'Done' }).click();
    await expect(page.getByText(password)).toHaveCount(0);

    const newcomer = await browser.newPage();
    await submitLogIn(newcomer, email, password);
    const own = `Own-${crypto.randomUUID()}`;
    await newcomer.locator('#password-new').fill(own);
    await newcomer.locator('#password-confirm').fill(own);
    await newcomer.locator('form button[type="submit"]').first().click();

    const menu = newcomer.getByRole('navigation', { name: 'Workspaces' });
    await expect(menu.getByRole('link', { name: 'Maintenance tickets' })).toBeVisible();
    await newcomer.close();
  });

  test('the new account form has no serious accessibility violation, in both languages', async ({
    page,
  }) => {
    await logIn(page, ADMIN);
    await page.getByRole('link', { name: 'Accounts and roles' }).click();
    await page.getByRole('button', { name: 'New account' }).click();
    await expect(page.getByRole('dialog', { name: 'New account' })).toBeVisible();
    await expectNoSeriousAccessibilityViolations(page);
    await page.keyboard.press('Escape');

    await switchLanguage(page, 'pt');
    await page.getByRole('button', { name: 'Nova conta' }).click();
    await expect(page.getByRole('dialog', { name: 'Nova conta' })).toBeVisible();
    await expectNoSeriousAccessibilityViolations(page);
  });

  test('an operator cannot create accounts through the API', async () => {
    const operator = await tokenFor(OPERATOR);

    await expect(
      call(operator, 'POST', '/api/v1/admin/accounts', {
        firstName: 'Nuno',
        lastName: 'Faria',
        email,
        role: 'TECHNICIAN',
      }),
    ).rejects.toThrow('403');
  });
});
