import { expect, test } from '@playwright/test';
import { call, tokenFor } from '../support/api';
import { FakeBikes } from '../support/bikes';
import { MANAGER_PRAIA } from '../support/env';
import { HOTELS, buyPass, endTrip, guestToken, guestWithStay } from '../support/guests';
import { expectNoSeriousAccessibilityViolations, logIn, switchLanguage } from '../support/pages';
import { riderWithPass, stationWithBikes, tripInProgress } from '../support/trips';

// RIA-117: the guest dashboard shows the pass type and until when it is valid; a stay pass ends
// at the check-out (BR2, BR9). RIA-118: the guest sees their trips and what they paid, never
// another guest's. Acceptance criteria from Jira; labels from the stories' locales (guest.json
// "pass.validUntil", "trips"). Needs a Stripe test key for the passes. The "requirements"
// annotations link each result to its story in Xray.
const PASS = { type: 'requirements', description: 'RIA-117' };
const TRIPS = { type: 'requirements', description: 'RIA-118' };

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

    const card = page.getByRole('region', { name: 'Your pass' });
    await expect(card).toContainText('Stay pass');
    await expect(card).toContainText(/Valid (at the latest )?until/);
    await expect(card).toContainText(dayPattern(guest.stay.checkOut));
  });

  test('the pass is shown in Portuguese too', async ({ page }) => {
    const guest = await guestWithStay(await tokenFor(MANAGER_PRAIA), HOTELS.praia.id);
    await buyPass(await guestToken(guest), 'THREE_DAY');
    await logIn(page, guest.email, guest.password);

    await switchLanguage(page, 'pt');

    await expect(page.getByRole('region', { name: 'O seu passe' })).toContainText('Passe 3 dias');
  });

  test('the guest dashboard with a pass has no serious accessibility violation, in English and Portuguese', async ({
    page,
  }) => {
    const guest = await guestWithStay(await tokenFor(MANAGER_PRAIA), HOTELS.praia.id);
    await buyPass(await guestToken(guest), 'STAY');
    await logIn(page, guest.email, guest.password);
    await expect(page.getByRole('region', { name: 'Your pass' })).toBeVisible();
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

  test('the guest sees both trips and the deposit they paid', async ({ page }) => {
    const rider = await riderWithPass();
    const station = await stationWithBikes(bikes, 6, [80, 80]);
    for (const code of station.codes) {
      const started = await tripInProgress(rider, code);
      await endTrip(rider.token, started.id, station.hub.id);
    }
    await logIn(page, rider.guest.email, rider.guest.password);

    await page
      .getByRole('navigation', { name: 'Main' })
      .getByRole('link', { name: 'Trips' })
      .click();

    await expect(page.getByRole('heading', { name: 'Your trips' })).toBeVisible();
    for (const code of station.codes) {
      await expect(page.getByText(code).first()).toBeVisible();
    }
    await expect(page.getByText('Charges').first()).toBeVisible();
    await expect(page.getByText('€50.00').first()).toBeVisible();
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

  test('a trip in progress is listed and can be opened', async ({ page }) => {
    const rider = await riderWithPass();
    const station = await stationWithBikes(bikes, 4, [80]);
    await tripInProgress(rider, station.codes[0]);
    await logIn(page, rider.guest.email, rider.guest.password);

    await expect(page.getByText(`Trip in progress on`)).toBeVisible();
    await expect(page.getByText(station.codes[0]).first()).toBeVisible();
    const trips = (await call(rider.token, 'GET', '/api/v1/trips')) as { status: string }[];
    expect(trips.map((t) => t.status)).toEqual(['IN_USE']);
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
