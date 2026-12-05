import { expect, test, type Page } from '@playwright/test';
import { tokenFor } from '../support/api';
import { FakeBikes } from '../support/bikes';
import { ADMIN, OPERATOR } from '../support/env';
import { setCapacity, trip, vehiclesAt, type Hub } from '../support/guests';
import { expectNoSeriousAccessibilityViolations, logIn, switchLanguage } from '../support/pages';
import { riderWithPass, stationWithBikes, tripInProgress, type Rider } from '../support/trips';

// RIA-55: the guest ends the trip at any hub with a free slot; a full hub is refused and the
// nearest hubs with a free slot are suggested (BR10). Mirrors RIA-55-end-trip-at-hub.feature and
// the capacity scenario of RIA-96-usage-rules.feature. The hubs are new to the run, placed where
// the feature places Marés Praia, Marés Salinas and Marés Centro. Needs a Stripe test key for the
// pass. The "requirements" annotation links each result to the story in Xray.
const STORY = { type: 'requirements', description: 'RIA-55' };

const PRAIA = { latitude: 40.6405, longitude: -8.7538 };
const SALINAS = { latitude: 40.651, longitude: -8.682 };
const CENTRO = { latitude: 40.6443, longitude: -8.6455 };

function endDialog(page: Page) {
  return page.getByRole('dialog', { name: 'End trip' });
}

async function openEndDialog(page: Page, rider: Rider): Promise<void> {
  await logIn(page, rider.guest.email, rider.guest.password);
  await page.getByRole('button', { name: 'End trip' }).click();
  await expect(endDialog(page)).toBeVisible();
}

async function chooseHub(page: Page, hub: Hub): Promise<void> {
  await endDialog(page).getByText(hub.name, { exact: true }).first().click();
}

test.describe('End a trip at a hub @RIA-55', { annotation: STORY }, () => {
  let bikes: FakeBikes;

  test.beforeAll(async () => {
    bikes = await FakeBikes.connect();
  });

  test.afterAll(async () => {
    await bikes.disconnect();
  });

  test('the guest ends the trip at a hub with a free slot @BR10', async ({ page }) => {
    const rider = await riderWithPass();
    const start = await stationWithBikes(bikes, 4, [80]);
    const destination = await stationWithBikes(bikes, 10, [80, 80, 80, 80, 80, 80, 80, 80, 80]);
    const started = await tripInProgress(rider, start.codes[0]);
    await openEndDialog(page, rider);

    await chooseHub(page, destination.hub);
    await endDialog(page)
      .getByRole('button', { name: `End at ${destination.hub.name}` })
      .click();

    await expect(page.getByText(`Trip ended at ${destination.hub.name}.`)).toBeVisible();
    expect((await trip(rider.token, started.id)).status).toBe('ENDED');
    expect(bikes.commands).toContainEqual({ code: start.codes[0], command: 'LOCK' });
    const operator = await tokenFor(OPERATOR);
    const docked = (await vehiclesAt(operator, destination.hub.id)).find(
      (v) => v.code === start.codes[0],
    );
    expect(docked?.status).toBe('AVAILABLE');
  });

  test('the guest cannot end the trip at a full hub and the nearest hubs are suggested @BR10', async ({
    page,
  }) => {
    const rider = await riderWithPass();
    const start = await stationWithBikes(bikes, 4, [80]);
    const full = await stationWithBikes(bikes, 2, [80, 80], PRAIA);
    const salinas = await stationWithBikes(bikes, 8, [80], SALINAS);
    const centro = await stationWithBikes(bikes, 12, [80], CENTRO);
    await tripInProgress(rider, start.codes[0]);
    await openEndDialog(page, rider);

    const fullHub = endDialog(page).getByText(full.hub.name, { exact: true }).first();
    await expect(endDialog(page)).toContainText('Full right now');
    await fullHub.click();

    await expect(
      endDialog(page).getByRole('button', { name: `End at ${full.hub.name}` }),
    ).toHaveCount(0);
    // Nearest first, by straight-line distance from the full hub (architecture, section 7).
    await expect(endDialog(page).getByText('Nearest hubs with a free slot')).toBeVisible();
    await expect(endDialog(page)).toContainText(
      new RegExp(
        `Nearest hubs with a free slot[\\s\\S]*${salinas.hub.name}[\\s\\S]*${centro.hub.name}`,
      ),
    );
  });

  test('a hub that fills up before the guest confirms is refused and the trip goes on @BR10', async ({
    page,
  }) => {
    const rider = await riderWithPass();
    const start = await stationWithBikes(bikes, 4, [80]);
    const destination = await stationWithBikes(bikes, 4, [80, 80]);
    const started = await tripInProgress(rider, start.codes[0]);
    await openEndDialog(page, rider);
    await chooseHub(page, destination.hub);

    await setCapacity(await tokenFor(ADMIN), destination.hub.id, 2);
    await endDialog(page)
      .getByRole('button', { name: `End at ${destination.hub.name}` })
      .click();

    await expect(
      page.getByText('That hub filled up a moment ago. Choose one with a free slot.'),
    ).toBeVisible();
    expect((await trip(rider.token, started.id)).status).toBe('IN_USE');
  });

  test('the end trip dialog has no serious accessibility violation, in English and Portuguese', async ({
    page,
  }) => {
    const rider = await riderWithPass();
    const start = await stationWithBikes(bikes, 4, [80]);
    await tripInProgress(rider, start.codes[0]);
    await openEndDialog(page, rider);
    await expectNoSeriousAccessibilityViolations(page);
    await page.keyboard.press('Escape');

    await switchLanguage(page, 'pt');
    await page.getByRole('button', { name: 'Terminar viagem' }).click();
    await expectNoSeriousAccessibilityViolations(page);
  });
});
