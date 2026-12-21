import { expect, test } from '@playwright/test';
import { ADMIN, GUEST, MANAGER_PRAIA, OPERATOR, TECHNICIAN } from '../support/env';
import { expectNoSeriousAccessibilityViolations, logIn } from '../support/pages';

// RIA-86: each role sees only the workspaces it needs, and an address outside them shows the
// "not part of your role" page. Mirrors the outline "Each role sees only the workspaces it needs"
// of RIA-86-login-and-roles.feature (workspace names in frontend/src/locales/en/workspaces.json).
// The "requirements" annotation links each result to the story in Xray.
const STORY = { type: 'requirements', description: 'RIA-86' };

const STAFF = [
  { role: 'operator', user: OPERATOR, menu: ['Fleet', 'Maintenance tickets'], denied: ['/hotel'] },
  {
    role: 'technician',
    user: TECHNICIAN,
    menu: ['Maintenance tickets'],
    denied: ['/fleet', '/hotel'],
  },
  {
    role: 'hotel manager',
    user: MANAGER_PRAIA,
    menu: ['Hotel backoffice'],
    denied: ['/fleet', '/maintenance'],
  },
  {
    role: 'admin',
    user: ADMIN,
    menu: ['Fleet', 'Maintenance tickets', 'Hotel backoffice', 'Accounts and roles'],
    denied: [],
  },
] as const;

test.describe('Log in and see only the features of my role @RIA-86', { annotation: STORY }, () => {
  for (const { role, user, menu } of STAFF) {
    test(`the ${role} sees only their workspaces`, async ({ page }) => {
      await logIn(page, user);

      // Top-level entries only: the hotel backoffice nests its own "Sections" links under its entry.
      const links = page.getByRole('navigation', { name: 'Workspaces' }).locator('> ul > li > a');
      await expect(links).toHaveText([...menu]);
    });
  }

  for (const { role, user, denied } of STAFF) {
    for (const path of denied) {
      test(`the ${role} opening ${path} is told it is not part of their role`, async ({ page }) => {
        await logIn(page, user);

        await page.goto(path);

        await expect(page.getByText('This area is not part of your role')).toBeVisible();
        await page.getByRole('link', { name: 'Back to my area' }).click();
        await expect(page.getByText('This area is not part of your role')).toHaveCount(0);
      });
    }
  }

  test('the guest sees the guest tabs and no staff workspace', async ({ page }) => {
    await logIn(page, GUEST);

    await expect(page.getByRole('navigation', { name: 'Main' }).getByRole('link')).toHaveText([
      'Bikes',
      'Map',
      'Trips',
      'Routes',
    ]);
    await expect(page.getByRole('navigation', { name: 'Workspaces' })).toHaveCount(0);
  });

  for (const path of ['/fleet', '/maintenance', '/hotel']) {
    test(`the guest opening ${path} is told it is not part of their role`, async ({ page }) => {
      await logIn(page, GUEST);

      await page.goto(path);

      await expect(page.getByText('This area is not part of your role')).toBeVisible();
    });
  }

  test('a staff member opening the guest app is told it is not part of their role', async ({
    page,
  }) => {
    await logIn(page, OPERATOR);

    await page.goto('/guest');

    await expect(page.getByText('This area is not part of your role')).toBeVisible();
  });

  test('an address that does not exist shows the not found page', async ({ page }) => {
    await logIn(page, OPERATOR);

    await page.goto('/no-such-page');

    await expect(page.getByText('There is no page here')).toBeVisible();
    await page.getByRole('link', { name: 'Go to the start' }).click();
    await expect(page.getByRole('heading', { level: 1, name: 'Fleet' })).toBeVisible();
  });

  for (const path of ['/fleet', '/maintenance', '/hotel', '/guest']) {
    test(`a visitor who has not logged in cannot open ${path}`, async ({ page }) => {
      await page.goto(path);

      await expect(page.getByRole('heading', { level: 1 })).toHaveText(
        /^(Vila Ria, at your own pace\.|Log in)$/,
      );
      await expect(page.getByRole('navigation', { name: /^(Workspaces|Main)$/ })).toHaveCount(0);
    });
  }

  test('the not part of your role page has no serious accessibility violation', async ({
    page,
  }) => {
    await logIn(page, GUEST);
    await page.goto('/fleet');
    await expect(page.getByText('This area is not part of your role')).toBeVisible();

    await expectNoSeriousAccessibilityViolations(page);
  });
});
