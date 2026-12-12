import { devices, expect, test, type Page } from '@playwright/test';
import { tokenFor } from '../support/api';
import { FakeBikes } from '../support/bikes';
import { MANAGER_PRAIA } from '../support/env';
import { GUEST_PASSWORD, HOTELS, guestWithStay, newGuestEmail, stayAt } from '../support/guests';
import { expectNoSeriousAccessibilityViolations, fillKeycloakLogin, logIn } from '../support/pages';
import { stationWithBikes } from '../support/trips';

// The guest app is used on a phone at the hotel (personas, product specification), and the UI
// must be responsive (CLAUDE.md, architecture constraints). These tests repeat the guest's first
// steps on a phone: nothing wider than the screen, and the flow works with touch. Each test names
// the story whose flow it covers in its own "requirements" annotation, for Xray.
const { defaultBrowserType: _browser, ...PHONE } = devices['Pixel 7'];
test.use({ ...PHONE });

const SIGN_UP = { type: 'requirements', description: 'RIA-51' };
const FIND_BIKES = { type: 'requirements', description: 'RIA-53' };
const BUY_PASS = { type: 'requirements', description: 'RIA-52' };

/** The page is no wider than the viewport: no sideways scrolling on a phone. */
async function expectNoHorizontalOverflow(page: Page): Promise<void> {
  const overflow = await page.evaluate(
    () => document.documentElement.scrollWidth - document.documentElement.clientWidth,
  );
  expect(overflow).toBeLessThanOrEqual(0);
}

test.describe('Guest flows on a phone', () => {
  test(
    'on a phone, the landing and sign-up pages fit the screen',
    { annotation: SIGN_UP },
    async ({ page }) => {
      await page.goto('/');
      await expect(page.getByRole('heading', { level: 1 })).toBeVisible();
      await expectNoHorizontalOverflow(page);

      await page.getByRole('link', { name: 'Create an account' }).tap();
      await expect(
        page.getByRole('heading', { level: 1, name: 'Create your account' }),
      ).toBeVisible();
      await expectNoHorizontalOverflow(page);
    },
  );

  test('on a phone, a guest signs up and logs in', { annotation: SIGN_UP }, async ({ page }) => {
    const stay = await stayAt(await tokenFor(MANAGER_PRAIA), HOTELS.praia.id);
    const email = newGuestEmail();
    await page.goto('/sign-up');

    await page.getByLabel('Stay code').fill(stay.stayCode);
    await page.getByLabel('Email').fill(email);
    await page.getByLabel('Password').fill(GUEST_PASSWORD);
    await page.getByRole('button', { name: 'Create account' }).tap();
    await fillKeycloakLogin(page, email, GUEST_PASSWORD);

    await expect(page.getByRole('navigation', { name: 'Main' })).toBeVisible();
    await expectNoHorizontalOverflow(page);
  });

  test(
    'on a phone, the guest sees the bikes of a hub',
    { annotation: FIND_BIKES },
    async ({ page }) => {
      const bikes = await FakeBikes.connect();
      try {
        const { hub, codes } = await stationWithBikes(bikes, 4, [80]);
        const guest = await guestWithStay(await tokenFor(MANAGER_PRAIA), HOTELS.praia.id);
        await logIn(page, guest.email, guest.password);

        await page.getByRole('tab', { name: new RegExp(`^${hub.name}`) }).tap();

        await expect(page.getByRole('button', { name: `Unlock ${codes[0]}` })).toBeVisible();
        await expectNoHorizontalOverflow(page);
      } finally {
        await bikes.disconnect();
      }
    },
  );

  test(
    'on a phone, the pass dialog of a guest without a pass fits the screen',
    { annotation: BUY_PASS },
    async ({ page }) => {
      const bikes = await FakeBikes.connect();
      try {
        const { hub, codes } = await stationWithBikes(bikes, 4, [80]);
        const guest = await guestWithStay(await tokenFor(MANAGER_PRAIA), HOTELS.praia.id);
        await logIn(page, guest.email, guest.password);
        await page.getByRole('tab', { name: new RegExp(`^${hub.name}`) }).tap();

        await page.getByRole('button', { name: `Unlock ${codes[0]}` }).tap();

        const dialog = page.getByRole('dialog', { name: 'Choose your pass' });
        await expect(dialog.getByRole('button', { name: 'Pay and get the pass' })).toBeInViewport();
        await expectNoHorizontalOverflow(page);
        await expectNoSeriousAccessibilityViolations(page);
      } finally {
        await bikes.disconnect();
      }
    },
  );
});
