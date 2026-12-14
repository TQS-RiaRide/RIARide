import { expect, test, type Page } from '@playwright/test';
import { tokenFor } from '../support/api';
import { FakeBikes } from '../support/bikes';
import { ADMIN, OPERATOR } from '../support/env';
import { setCapacity, vehiclesAt } from '../support/guests';
import { expectNoSeriousAccessibilityViolations, logIn, switchLanguage } from '../support/pages';
import {
  endDialog,
  rideInUi,
  riderWithPass,
  stationWithBikes,
  tripInProgress,
  type Rider,
  type Station,
} from '../support/trips';

// RIA-55: the guest ends the trip at any hub with a free slot; a full hub cannot be chosen, and a
// hub that fills up before the guest confirms is refused with the nearest hubs that have a free
// slot (BR10). Mirrors RIA-55-end-trip-at-hub.feature and the capacity scenario of
// RIA-96-usage-rules.feature. The hubs are new to the run, placed where the feature places Marés
// Praia, Marés Salinas and Marés Centro. Needs a Stripe test key for the pass. The "requirements"
// annotation links each result to the story in Xray.
const STORY = { type: 'requirements', description: 'RIA-55' };

// The feature's three hubs, moved together to a spot of their own for each run (same distances
// between them), so hubs that earlier runs left at the same place are never the nearest.
function featureHubs() {
  const lat = 37 + Math.random() * 3;
  const lon = -9 + Math.random() * 2;
  return {
    praia: { latitude: lat, longitude: lon },
    salinas: { latitude: lat + (40.651 - 40.6405), longitude: lon + (-8.682 + 8.7538) },
    centro: { latitude: lat + (40.6443 - 40.6405), longitude: lon + (-8.6455 + 8.7538) },
  };
}

function hubRadio(page: Page, station: Station) {
  return endDialog(page).getByRole('radio', { name: new RegExp(`^${station.hub.name} `) });
}

async function ridingFrom(page: Page, rider: Rider, start: Station): Promise<void> {
  await logIn(page, rider.guest.email, rider.guest.password);
  await rideInUi(page, start.hub, start.codes[0]);
}

test.describe('End a trip at a hub @RIA-55', { annotation: STORY }, () => {
  let bikes: FakeBikes;

  test.beforeAll(async () => {
    bikes = await FakeBikes.connect();
  });

  test.afterAll(async () => {
    await bikes.disconnect();
  });

  test('the guest ends the trip at a hub with a free slot @BR10 @smoke', async ({ page }) => {
    const rider = await riderWithPass();
    const start = await stationWithBikes(bikes, 4, [80]);
    const destination = await stationWithBikes(bikes, 10, [80, 80, 80, 80, 80, 80, 80, 80, 80]);
    await ridingFrom(page, rider, start);

    await page.getByRole('button', { name: 'End trip' }).click();
    await expect(hubRadio(page, destination)).toHaveAccessibleName(
      `${destination.hub.name} 1 free slot`,
    );
    await hubRadio(page, destination).check();
    await endDialog(page)
      .getByRole('button', { name: `End at ${destination.hub.name}` })
      .click();

    await expect(page.getByText(`Trip ended at ${destination.hub.name}.`)).toBeVisible();
    await expect
      .poll(() => bikes.commands)
      .toContainEqual({ code: start.codes[0], command: 'LOCK' });
    const operator = await tokenFor(OPERATOR);
    await expect
      .poll(
        async () =>
          (await vehiclesAt(operator, destination.hub.id)).find((v) => v.code === start.codes[0])
            ?.status,
      )
      .toBe('AVAILABLE');
  });

  test('a full hub cannot be chosen to end the trip @BR10', async ({ page }) => {
    const rider = await riderWithPass();
    const start = await stationWithBikes(bikes, 4, [80]);
    const full = await stationWithBikes(bikes, 2, [80, 80]);
    await ridingFrom(page, rider, start);

    await page.getByRole('button', { name: 'End trip' }).click();

    await expect(hubRadio(page, full)).toHaveAccessibleName(`${full.hub.name} Full right now`);
    await expect(hubRadio(page, full)).toBeDisabled();
  });

  test('a hub that fills up before the guest confirms is refused and the nearest free hubs are suggested @BR10', async ({
    page,
  }) => {
    const rider = await riderWithPass();
    const start = await stationWithBikes(bikes, 4, [80]);
    const at = featureHubs();
    const praia = await stationWithBikes(bikes, 10, [80, 80, 80, 80, 80, 80, 80, 80, 80], at.praia);
    const salinas = await stationWithBikes(bikes, 8, [80], at.salinas);
    const centro = await stationWithBikes(bikes, 12, [80], at.centro);
    await ridingFrom(page, rider, start);
    await page.getByRole('button', { name: 'End trip' }).click();
    await hubRadio(page, praia).check();

    await setCapacity(await tokenFor(ADMIN), praia.hub.id, 9);
    await endDialog(page)
      .getByRole('button', { name: `End at ${praia.hub.name}` })
      .click();

    await expect(
      page.getByText('That hub filled up a moment ago. Choose one with a free slot.'),
    ).toBeVisible();
    await expect(page.getByText('Nearest hubs with a free slot')).toBeVisible();
    const text = await endDialog(page).innerText();
    const nearest = text.slice(text.indexOf('Nearest hubs with a free slot'));
    expect(nearest.indexOf(salinas.hub.name)).toBeGreaterThan(-1);
    expect(nearest.indexOf(centro.hub.name)).toBeGreaterThan(nearest.indexOf(salinas.hub.name));
    // The trip goes on: the bike is still out, not docked at any of the hubs.
    const operator = await tokenFor(OPERATOR);
    expect((await vehiclesAt(operator, praia.hub.id)).map((v) => v.code)).not.toContain(
      start.codes[0],
    );
  });

  test('a trip started on another device can be ended here', async ({ page }) => {
    const rider = await riderWithPass();
    const start = await stationWithBikes(bikes, 4, [80]);
    await tripInProgress(rider, start.codes[0]);

    await logIn(page, rider.guest.email, rider.guest.password);

    await page.getByRole('link', { name: `Trip in progress on ${start.codes[0]}` }).click();
    await expect(page.getByRole('button', { name: 'End trip' })).toBeVisible();
  });

  test('the end trip dialog has no serious accessibility violation, in English and Portuguese', async ({
    page,
  }) => {
    const rider = await riderWithPass();
    const start = await stationWithBikes(bikes, 4, [80]);
    await ridingFrom(page, rider, start);
    await page.getByRole('button', { name: 'End trip' }).click();
    await expectNoSeriousAccessibilityViolations(page);
    await endDialog(page).getByRole('button', { name: 'Close' }).click();

    await switchLanguage(page, 'pt');
    await page.getByRole('button', { name: 'Terminar viagem' }).click();
    await expectNoSeriousAccessibilityViolations(page);
  });
});
