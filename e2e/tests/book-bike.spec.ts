import { expect, test } from '@playwright/test';
import { tokenFor } from '../support/api';
import { FakeBikes } from '../support/bikes';
import { OPERATOR } from '../support/env';
import { vehiclesAt } from '../support/guests';
import { expectNoSeriousAccessibilityViolations, logIn, switchLanguage } from '../support/pages';
import { riderWithPass, stationWithBikes } from '../support/trips';

// RIA-90: a guest books a bike in advance and it is held for 15 minutes (BR11); a trip started on
// the booked bike uses the booking. Mirrors RIA-90-book-a-bike-in-advance.feature; the MVP asks
// the guest to "book or start immediately" (CLAUDE.md). The expiry after 15 minutes needs a fixed
// clock and stays in Cucumber. The UI text for booking is not in the locales yet, so the action is
// found by its verb ("Book"). Needs a Stripe test key for the pass. The guest home with a bike
// booked is a page state no other spec reaches, so it gets axe in both languages (RIA-129, T8).
// The "requirements" annotation links each result to the story in Xray.
const STORY = { type: 'requirements', description: 'RIA-90' };

test.describe('Book a bike in advance @RIA-90', { annotation: STORY }, () => {
  let bikes: FakeBikes;

  test.beforeAll(async () => {
    bikes = await FakeBikes.connect();
  });

  test.afterAll(async () => {
    await bikes.disconnect();
  });

  test('booking an available bike reserves it for 15 minutes @BR11 @smoke', async ({ page }) => {
    const rider = await riderWithPass();
    const { hub, codes } = await stationWithBikes(bikes, 4, [80]);
    await logIn(page, rider.guest.email, rider.guest.password);
    await page.getByRole('tab', { name: new RegExp(`^${hub.name}`) }).click();

    await page.getByRole('button', { name: new RegExp(`^Book ${codes[0]}`) }).click();

    // The hold is shown for the booked bike: its code and the 15 minutes in the same message.
    await expect(page.getByText(new RegExp(`${codes[0]}[\\s\\S]*15 min`))).toBeVisible();
    const operator = await tokenFor(OPERATOR);
    await expect
      .poll(
        async () => (await vehiclesAt(operator, hub.id)).find((v) => v.code === codes[0])?.status,
      )
      .toBe('RESERVED');
  });

  test('a trip started on the booked bike uses the booking @BR11', async ({ page }) => {
    const rider = await riderWithPass();
    const { hub, codes } = await stationWithBikes(bikes, 4, [80]);
    await logIn(page, rider.guest.email, rider.guest.password);
    await page.getByRole('tab', { name: new RegExp(`^${hub.name}`) }).click();
    await page.getByRole('button', { name: new RegExp(`^Book ${codes[0]}`) }).click();
    const operator = await tokenFor(OPERATOR);
    const statusOf = async () =>
      (await vehiclesAt(operator, hub.id)).find((v) => v.code === codes[0])?.status;
    await expect.poll(statusOf).toBe('RESERVED');

    await page.getByRole('button', { name: `Unlock ${codes[0]}` }).click();

    await expect(page.getByRole('heading', { level: 1, name: `Riding ${codes[0]}` })).toBeVisible();
    // The booking was used: the bike left the hub on the trip instead of staying held.
    await expect.poll(statusOf).toBeUndefined();
  });

  test('the guest home with a booked bike has no serious accessibility violation, in English and Portuguese', async ({
    page,
  }) => {
    const rider = await riderWithPass();
    const { hub, codes } = await stationWithBikes(bikes, 4, [80]);
    await logIn(page, rider.guest.email, rider.guest.password);
    await page.getByRole('tab', { name: new RegExp(`^${hub.name}`) }).click();
    await page.getByRole('button', { name: new RegExp(`^Book ${codes[0]}`) }).click();
    await expect(page.getByText(new RegExp(`${codes[0]}[\\s\\S]*15 min`))).toBeVisible();
    await expectNoSeriousAccessibilityViolations(page);

    await switchLanguage(page, 'pt');
    await expectNoSeriousAccessibilityViolations(page);
  });
});
