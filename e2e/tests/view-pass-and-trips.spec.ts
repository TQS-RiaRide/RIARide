import { expect, test } from '@playwright/test';
import { tokenFor } from '../support/api';
import { FakeBikes } from '../support/bikes';
import { MANAGER_PRAIA } from '../support/env';
import { HOTELS, buyPass, endTrip, guestToken, guestWithStay } from '../support/guests';
import {
  expectNoRawTranslationKeys,
  expectNoSeriousAccessibilityViolations,
  logIn,
  switchLanguage,
} from '../support/pages';
import {
  endInUi,
  passCard,
  rideInUi,
  riderWithPass,
  stationWithBikes,
  tripInProgress,
} from '../support/trips';

// RIA-117: the guest dashboard shows the pass type and until when it is valid; a stay pass ends
// at the check-out (BR2, BR9). RIA-118: the guest sees their trips and what they paid, never
// another guest's. Acceptance criteria from Jira; labels from the stories' locales (guest.json
// "pass.validUntil", "trips"). Needs a Stripe test key for the passes. The "requirements"
// annotations link each result to its story in Xray.
const PASS = { type: 'requirements', description: 'RIA-117' };
const TRIPS = { type: 'requirements', description: 'RIA-118' };

/** 4000 → "€40.00", as the UI writes amounts in English. */
function euros(cents: number): string {
  return `€${(cents / 100).toFixed(2)}`;
}

/** The check-out day as the UI may write it in English: "8 Dec", "Dec 8", "08/12/2026"… */
function dayPattern(isoDate: string): RegExp {
  const date = new Date(`${isoDate}T12:00:00Z`);
  const day = date.getUTCDate();
  const month = date.toLocaleString('en-GB', { month: 'short', timeZone: 'UTC' });
  const dd = String(day).padStart(2, '0');
  const mm = String(date.getUTCMonth() + 1).padStart(2, '0');
  return new RegExp(`(${day} ${month}|${month} ${day}|${dd}/${mm})`);
}

test.describe('View my pass @RIA-117', { annotation: PASS }, () => {
  test('an active stay pass shows that it ends at the check-out @BR2 @BR9', async ({ page }) => {
    const guest = await guestWithStay(await tokenFor(MANAGER_PRAIA), HOTELS.praia.id);
    await buyPass(await guestToken(guest), 'STAY');

    await logIn(page, guest.email, guest.password);

    const card = passCard(page);
    await expect(card).toContainText('Stay pass');
    await expect(card).toContainText(/Valid (at the latest )?until/);
    await expect(card).toContainText(dayPattern(guest.stay.checkOut));
  });

  test('the pass is shown in Portuguese too', async ({ page }) => {
    const guest = await guestWithStay(await tokenFor(MANAGER_PRAIA), HOTELS.praia.id);
    await buyPass(await guestToken(guest), 'THREE_DAY');
    await logIn(page, guest.email, guest.password);

    await switchLanguage(page, 'pt');

    await expect(page.getByRole('region').filter({ hasText: 'Passe 3 dias' })).toBeVisible();
    await expectNoRawTranslationKeys(page);
  });

  test('the guest dashboard with a pass has no serious accessibility violation, in English and Portuguese', async ({
    page,
  }) => {
    const guest = await guestWithStay(await tokenFor(MANAGER_PRAIA), HOTELS.praia.id);
    await buyPass(await guestToken(guest), 'STAY');
    await logIn(page, guest.email, guest.password);
    await expect(passCard(page)).toBeVisible();
    await expectNoSeriousAccessibilityViolations(page);

    await switchLanguage(page, 'pt');
    await expectNoSeriousAccessibilityViolations(page);
  });
});

test.describe('View trips and charges @RIA-118', { annotation: TRIPS }, () => {
  let bikes: FakeBikes;

  test.beforeAll(async () => {
    bikes = await FakeBikes.connect();
  });

  test.afterAll(async () => {
    await bikes.disconnect();
  });

  test('the guest sees both trips and the charges they paid', async ({ page }) => {
    const rider = await riderWithPass();
    const station = await stationWithBikes(bikes, 6, [80, 80]);
    await logIn(page, rider.guest.email, rider.guest.password);
    for (const code of station.codes) {
      await page.goto('/guest');
      await rideInUi(page, station.hub, code);
      await endInUi(page, station.hub);
    }

    await page
      .getByRole('navigation', { name: 'Main' })
      .getByRole('link', { name: 'Trips' })
      .click();

    await expect(page.getByRole('heading', { name: 'Your trips' })).toBeVisible();
    for (const code of station.codes) {
      await expect(page.getByText(code).first()).toBeVisible();
    }
    const charges = page.getByRole('region', { name: 'Charges' });
    await expect(charges).toContainText('Stay pass');
    await expect(charges).toContainText(euros(rider.pass.priceCents));
    await expect(charges).toContainText(euros(rider.pass.depositCents));
    // RIA-1140: the charges come from the guest's pass history, with the state of the deposit
    // (BR5). A closed pass needs the stay to end, which this stack cannot be moved to: the
    // Cucumber scenario of RIA-118 covers it with a fixed clock.
    await expect(charges).toContainText('Held');
  });

  test("a guest never sees another guest's trips", async ({ page }) => {
    const other = await riderWithPass();
    const station = await stationWithBikes(bikes, 4, [80]);
    const started = await tripInProgress(other, station.codes[0]);
    await endTrip(other.token, started.id, station.hub.id);
    const guest = await guestWithStay(await tokenFor(MANAGER_PRAIA), HOTELS.praia.id);

    await logIn(page, guest.email, guest.password);
    await page
      .getByRole('navigation', { name: 'Main' })
      .getByRole('link', { name: 'Trips' })
      .click();

    await expect(page.getByText('No trips yet')).toBeVisible();
    await expect(page.getByText(station.codes[0])).toHaveCount(0);
  });

  // The platform keeps the guest's trips (GET /api/v1/trips); a trip started on another device,
  // or before the browser's storage was cleared, is still the guest's.
  test('a trip started on another device is listed in the trips', async ({ page }) => {
    const rider = await riderWithPass();
    const station = await stationWithBikes(bikes, 4, [80]);
    await tripInProgress(rider, station.codes[0]);
    await logIn(page, rider.guest.email, rider.guest.password);

    await page
      .getByRole('navigation', { name: 'Main' })
      .getByRole('link', { name: 'Trips' })
      .click();

    await expect(page.getByRole('region', { name: 'Trips' })).toContainText(station.codes[0]);
  });

  test('the trips page has no serious accessibility violation, in English and Portuguese', async ({
    page,
  }) => {
    const guest = await guestWithStay(await tokenFor(MANAGER_PRAIA), HOTELS.praia.id);
    await logIn(page, guest.email, guest.password);
    await page
      .getByRole('navigation', { name: 'Main' })
      .getByRole('link', { name: 'Trips' })
      .click();
    await expect(page.getByRole('heading', { name: 'Your trips' })).toBeVisible();
    await expectNoSeriousAccessibilityViolations(page);

    await switchLanguage(page, 'pt');
    await expectNoSeriousAccessibilityViolations(page);
  });
});
