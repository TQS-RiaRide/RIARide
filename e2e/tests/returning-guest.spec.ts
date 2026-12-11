import { expect, test } from '@playwright/test';
import { tokenFor } from '../support/api';
import { APP_URL, MANAGER_CENTRO } from '../support/env';
import { HOTELS, guestToken, guestWithStay, stayAt } from '../support/guests';
import { expectNoSeriousAccessibilityViolations, logIn, switchLanguage } from '../support/pages';

// RIA-1142: a returning guest adds a new stay to their account. The platform refuses to register a
// stay that has already ended, and the tests do not change the clock, so adding a stay after one
// ended is covered by Cucumber (fixed clock, RIA-1142-returning-guest.feature). Here: the guest of
// a running stay is not asked for a code, the platform refuses to replace that stay, and the form
// an ended stay shows is checked by answering the one read that says whether it ended.
const STORY = { type: 'requirements', description: 'RIA-1142' };

const NEW_CODE_FIELD = 'New stay code';

test.describe('A returning guest @RIA-1142', { annotation: STORY }, () => {
  let manager: string;

  test.beforeEach(async () => {
    manager = await tokenFor(MANAGER_CENTRO);
  });

  test('a guest whose stay is running is not asked for a new code, and cannot replace the stay @BR1', async ({
    page,
  }) => {
    const guest = await guestWithStay(manager, HOTELS.centro.id);
    const other = await stayAt(manager, HOTELS.centro.id);

    await logIn(page, guest.email, guest.password);
    await expect(page.getByRole('button', { name: /Buy a pass/ })).toBeVisible();
    await expect(page.getByLabel(NEW_CODE_FIELD)).toHaveCount(0);

    const refused = await fetch(`${APP_URL}/api/v1/guests/me/stays`, {
      method: 'POST',
      headers: {
        Authorization: `Bearer ${await guestToken(guest)}`,
        'Content-Type': 'application/json',
      },
      body: JSON.stringify({ stayCode: other.stayCode }),
    });
    expect(refused.status).toBe(409);
  });

  test('after the stay ended the guest is asked for the new code, in both languages', async ({
    page,
  }) => {
    const guest = await guestWithStay(manager, HOTELS.centro.id);
    const other = await stayAt(manager, HOTELS.centro.id);
    await page.route('**/api/v1/guests/me/stay', (route) =>
      route.fulfill({ json: { checkIn: '2026-01-01', checkOut: '2026-01-03', ended: true } }),
    );

    await logIn(page, guest.email, guest.password);
    await expect(
      page.getByRole('heading', { level: 2, name: 'Your stay has ended' }),
    ).toBeVisible();
    await expectNoSeriousAccessibilityViolations(page);

    // The platform itself still sees a running stay, so it refuses and the form stays.
    await page.getByLabel(NEW_CODE_FIELD).fill(other.stayCode);
    await page.getByRole('button', { name: 'Add stay' }).click();
    await expect(page.getByRole('alert')).toContainText('Your current stay has not ended yet.');

    await switchLanguage(page, 'pt');
    await expect(
      page.getByRole('heading', { level: 2, name: 'A sua estadia terminou' }),
    ).toBeVisible();
    await expectNoSeriousAccessibilityViolations(page);
  });
});
