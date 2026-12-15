import { expect, test, type Page } from '@playwright/test';
import { tokenFor } from '../support/api';
import { FakeBikes } from '../support/bikes';
import { MANAGER_PRAIA, OPERATOR } from '../support/env';
import { HOTELS, currentPass, guestWithStay, vehiclesAt, type Hub } from '../support/guests';
import { expectNoSeriousAccessibilityViolations, logIn, switchLanguage } from '../support/pages';
import {
  passCard,
  riderWithPass,
  stationWithBikes,
  tripInProgress,
  type Rider,
} from '../support/trips';

// RIA-54 and RIA-87: a guest with a pass starts a trip now from the bikes of a hub or with the
// code on the frame; the trip runs once telemetry confirms the unlock, which also activates the
// pass (BR4); one bike at a time (BR6); an unlock not confirmed within 30 s fails (BR13).
// Mirrors RIA-54-start-trip-now.feature and RIA-87-pass-activation.feature. The tests answer for
// the bikes over MQTT; a silenced bike never confirms. Needs a Stripe test key for the pass. The
// "requirements" annotations link each result to its story in Xray.
const START = { type: 'requirements', description: 'RIA-54' };
const ACTIVATION = { type: 'requirements', description: 'RIA-87' };

/** BR13: the platform gives up after 30 s; the UI may take a few more seconds to show it. */
const UNLOCK_TIMEOUT_MS = 45_000;

async function openHub(page: Page, rider: Rider, hub: Hub): Promise<void> {
  await logIn(page, rider.guest.email, rider.guest.password);
  await page.getByRole('tab', { name: new RegExp(`^${hub.name}`) }).click();
}

test.describe('Start a trip now @RIA-54', { annotation: START }, () => {
  let bikes: FakeBikes;

  test.beforeAll(async () => {
    bikes = await FakeBikes.connect();
  });

  test.afterAll(async () => {
    await bikes.disconnect();
  });

  test('starting a trip unlocks the bike and the trip runs once telemetry confirms it @BR6 @BR4 @smoke', async ({
    page,
  }) => {
    const rider = await riderWithPass();
    const { hub, codes } = await stationWithBikes(bikes, 4, [80]);
    const [code] = codes;
    await openHub(page, rider, hub);

    await page.getByRole('button', { name: `Unlock ${code}` }).click();

    await expect(page.getByRole('heading', { level: 1, name: /^Riding / })).toBeVisible();
    expect(bikes.commands).toContainEqual({ code, command: 'UNLOCK' });
    const operator = await tokenFor(OPERATOR);
    expect((await vehiclesAt(operator, hub.id)).map((v) => v.code)).not.toContain(code);
  });

  test('the guest starts a trip with the code on the frame', async ({ page }) => {
    const rider = await riderWithPass();
    const { codes } = await stationWithBikes(bikes, 4, [80]);
    await logIn(page, rider.guest.email, rider.guest.password);

    await page.getByRole('button', { name: 'Use a bike code' }).click();
    const dialog = page.getByRole('dialog', { name: 'Start with a bike code' });
    await dialog.getByLabel('Bike code').fill(codes[0]);
    await dialog.getByRole('button', { name: 'Unlock' }).click();

    await expect(page.getByRole('heading', { level: 1, name: /^Riding / })).toBeVisible();
  });

  test('a code that no bike has is refused', async ({ page }) => {
    const rider = await riderWithPass();
    await logIn(page, rider.guest.email, rider.guest.password);

    await page.getByRole('button', { name: 'Use a bike code' }).click();
    const dialog = page.getByRole('dialog', { name: 'Start with a bike code' });
    await dialog.getByLabel('Bike code').fill('EB-NO-SUCH-BIKE');
    await dialog.getByRole('button', { name: 'Unlock' }).click();

    await expect(
      page.getByText('No bike has this code. Check the code on the frame.'),
    ).toBeVisible();
  });

  test('a bike with 19 % battery cannot be started by its code @BR12', async ({ page }) => {
    const rider = await riderWithPass();
    const { codes } = await stationWithBikes(bikes, 4, [19]);
    await logIn(page, rider.guest.email, rider.guest.password);

    await page.getByRole('button', { name: 'Use a bike code' }).click();
    const dialog = page.getByRole('dialog', { name: 'Start with a bike code' });
    await dialog.getByLabel('Bike code').fill(codes[0]);
    await dialog.getByRole('button', { name: 'Unlock' }).click();

    // The refusal names the battery (RIA-1156).
    await expect(
      page.getByText("This bike's battery is too low to ride (below 20 %). Choose another bike."),
    ).toBeVisible();
    expect(bikes.commands.map((c) => c.code)).not.toContain(codes[0]);
  });

  test('a guest with a trip in progress cannot start another @BR6', async ({ page }) => {
    const rider = await riderWithPass();
    const { hub, codes } = await stationWithBikes(bikes, 4, [80, 80]);
    await tripInProgress(rider, codes[0]);
    await openHub(page, rider, hub);

    await page.getByRole('button', { name: 'Use a bike code' }).click();
    const dialog = page.getByRole('dialog', { name: 'Start with a bike code' });
    await dialog.getByLabel('Bike code').fill(codes[1]);
    await dialog.getByRole('button', { name: 'Unlock' }).click();

    await expect(page.getByText('You already have a bike. End that trip first.')).toBeVisible();
    const operator = await tokenFor(OPERATOR);
    const second = (await vehiclesAt(operator, hub.id)).find((v) => v.code === codes[1]);
    expect(second?.status).toBe('AVAILABLE');
  });

  test('a guest without a pass is asked to buy one first', async ({ page }) => {
    const guest = await guestWithStay(await tokenFor(MANAGER_PRAIA), HOTELS.praia.id);
    const { hub, codes } = await stationWithBikes(bikes, 4, [80]);
    await logIn(page, guest.email, guest.password);
    await page.getByRole('tab', { name: new RegExp(`^${hub.name}`) }).click();

    await page.getByRole('button', { name: `Unlock ${codes[0]}` }).click();

    await expect(page.getByRole('dialog', { name: 'Choose your pass' })).toBeVisible();
    expect(bikes.commands.map((c) => c.code)).not.toContain(codes[0]);
  });

  test('the trip fails when the unlock is not confirmed within 30 seconds @BR4 @BR11 @BR13', async ({
    page,
  }) => {
    test.setTimeout(UNLOCK_TIMEOUT_MS + 60_000);
    const rider = await riderWithPass();
    const { hub, codes } = await stationWithBikes(bikes, 4, [80]);
    const [code] = codes;
    bikes.silence(code);
    await openHub(page, rider, hub);

    await page.getByRole('button', { name: `Unlock ${code}` }).click();

    await expect(page.getByRole('heading', { level: 1, name: `Unlocking ${code}` })).toBeVisible();
    await expect(
      page.getByRole('heading', { level: 1, name: `Did not unlock ${code}` }),
    ).toBeVisible({
      timeout: UNLOCK_TIMEOUT_MS,
    });
    await expect(
      page.getByText(
        `The bike didn't unlock. Your pass wasn't used; ${code} is held for you for 15 minutes.`,
      ),
    ).toBeVisible();
    expect((await currentPass(rider.token))?.status).toBe('INACTIVE');
  });

  test('the trip screen has no serious accessibility violation, in English and Portuguese', async ({
    page,
  }) => {
    const rider = await riderWithPass();
    const { hub, codes } = await stationWithBikes(bikes, 4, [80]);
    await openHub(page, rider, hub);
    await page.getByRole('button', { name: `Unlock ${codes[0]}` }).click();
    await expect(page.getByRole('heading', { level: 1, name: /^Riding / })).toBeVisible();
    await expectNoSeriousAccessibilityViolations(page);

    await switchLanguage(page, 'pt');
    await expect(page.getByRole('button', { name: 'Terminar viagem' })).toBeVisible();
    await expectNoSeriousAccessibilityViolations(page);
  });
});

test.describe('Pass activation on first trip @RIA-87', { annotation: ACTIVATION }, () => {
  let bikes: FakeBikes;

  test.beforeAll(async () => {
    bikes = await FakeBikes.connect();
  });

  test.afterAll(async () => {
    await bikes.disconnect();
  });

  test('the first confirmed unlock activates a 1-day pass for 24 hours @BR2 @BR4', async ({
    page,
  }) => {
    const rider = await riderWithPass('ONE_DAY');
    const { hub, codes } = await stationWithBikes(bikes, 4, [80]);
    await openHub(page, rider, hub);
    await expect(passCard(page)).toContainText('Not started');

    await page.getByRole('button', { name: `Unlock ${codes[0]}` }).click();
    await expect(page.getByRole('heading', { level: 1, name: /^Riding / })).toBeVisible();

    const pass = await currentPass(rider.token);
    expect(pass?.status).toBe('ACTIVE');
    const hours = (Date.parse(pass?.expiresAt ?? '') - Date.now()) / 3_600_000;
    expect(hours).toBeGreaterThan(23.5);
    expect(hours).toBeLessThanOrEqual(24);
    await page.goto('/guest');
    await expect(passCard(page)).toContainText('Active');
  });
});
