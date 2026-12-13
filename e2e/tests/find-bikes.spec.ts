import { expect, test, type Page } from '@playwright/test';
import { tokenFor } from '../support/api';
import { FakeBikes } from '../support/bikes';
import { MANAGER_PRAIA, OPERATOR } from '../support/env';
import {
  HOTELS,
  guestWithStay,
  newHub,
  registerBike,
  setVehicleStatus,
  unique,
  uniqueBikeCode,
  vehiclesAt,
  type Guest,
  type Hub,
} from '../support/guests';
import { expectNoSeriousAccessibilityViolations, logIn, switchLanguage } from '../support/pages';

// RIA-53 and RIA-59: a guest sees, per hub, only the bikes they can book: available and with at
// least 20 % battery, as telemetry reports it (BR12). Mirrors RIA-53-find-available-bikes.feature
// (batteries 90, 55, 20, 19 and 15) and RIA-59-block-low-battery.feature (a bike drops to 18 %).
// The tests report each bike's battery over MQTT, as the bikes do. The "requirements" annotation
// links each result to the story in Xray.
const FIND = { type: 'requirements', description: 'RIA-53' };
const LOW_BATTERY = { type: 'requirements', description: 'RIA-59' };

const BATTERIES = [90, 55, 20, 19, 15];

interface Fleet {
  hub: Hub;
  codes: string[];
}

async function hubWithBatteries(
  operator: string,
  bikes: FakeBikes,
  batteries: number[],
): Promise<Fleet> {
  const hub = await newHub(operator, unique('E2E bikes'), 10);
  const codes: string[] = [];
  for (const battery of batteries) {
    const code = uniqueBikeCode();
    await registerBike(operator, hub.id, code);
    await bikes.dock(code, hub.id, battery);
    codes.push(code);
  }
  // Telemetry is asynchronous: wait until the platform has every battery.
  await expect
    .poll(async () => (await vehiclesAt(operator, hub.id)).map((v) => v.batteryPct))
    .toEqual(expect.arrayContaining(batteries));
  return { hub, codes };
}

async function openHub(page: Page, guest: Guest, hub: Hub): Promise<void> {
  await logIn(page, guest.email, guest.password);
  await page.getByRole('tab', { name: new RegExp(`^${hub.name}`) }).click();
  await expect(page.getByRole('tab', { name: new RegExp(`^${hub.name}`) })).toHaveAttribute(
    'aria-selected',
    'true',
  );
}

test.describe('Find available bikes @RIA-53', { annotation: FIND }, () => {
  let bikes: FakeBikes;
  let operator: string;
  let guest: Guest;

  test.beforeAll(async () => {
    bikes = await FakeBikes.connect();
  });

  // Fresh for each test: an access token lasts 5 minutes (riaride-realm.json).
  test.beforeEach(async () => {
    operator = await tokenFor(OPERATOR);
    guest = await guestWithStay(await tokenFor(MANAGER_PRAIA), HOTELS.praia.id);
  });

  test.afterAll(async () => {
    await bikes.disconnect();
  });

  test('only available bikes with enough battery are shown as bookable @BR12', async ({ page }) => {
    const { hub, codes } = await hubWithBatteries(operator, bikes, BATTERIES);

    await openHub(page, guest, hub);

    const [b90, b55, b20, b19, b15] = codes;
    for (const code of [b90, b55, b20]) {
      await expect(page.getByRole('button', { name: `Unlock ${code}` })).toBeVisible();
    }
    for (const code of [b19, b15]) {
      await expect(page.getByRole('button', { name: `Unlock ${code}` })).toHaveCount(0);
    }
    await expect(page.getByText('+2 unavailable')).toBeVisible();
  });

  test('a bike in maintenance or retired is not offered', async ({ page }) => {
    const hub = await newHub(operator, unique('E2E bikes'), 10);
    const kept = await registerBike(operator, hub.id, uniqueBikeCode());
    const repaired = await registerBike(operator, hub.id, uniqueBikeCode());
    const retired = await registerBike(operator, hub.id, uniqueBikeCode());
    for (const bike of [kept, repaired, retired]) await bikes.dock(bike.code, hub.id, 80);
    await expect
      .poll(async () => (await vehiclesAt(operator, hub.id)).filter((v) => v.bookable).length)
      .toBe(3);
    await setVehicleStatus(operator, repaired.id, 'MAINTENANCE');
    await setVehicleStatus(operator, retired.id, 'RETIRED');

    await openHub(page, guest, hub);

    await expect(page.getByRole('button', { name: `Unlock ${kept.code}` })).toBeVisible();
    await expect(page.getByRole('button', { name: `Unlock ${repaired.code}` })).toHaveCount(0);
    await expect(page.getByRole('button', { name: `Unlock ${retired.code}` })).toHaveCount(0);
  });

  test('a hub with no bikes says so', async ({ page }) => {
    const hub = await newHub(operator, unique('E2E empty'), 4);

    await openHub(page, guest, hub);

    await expect(page.getByText('No bikes here right now')).toBeVisible();
  });

  test('the bikes have no serious accessibility violation, in English and Portuguese', async ({
    page,
  }) => {
    const { hub } = await hubWithBatteries(operator, bikes, [80, 10]);
    await openHub(page, guest, hub);
    await expectNoSeriousAccessibilityViolations(page);

    await switchLanguage(page, 'pt');
    await expect(page.getByRole('heading', { level: 2, name: 'Bicicletas' })).toBeVisible();
    await expectNoSeriousAccessibilityViolations(page);
  });
});

test.describe('Block bikes with low battery @RIA-59', { annotation: LOW_BATTERY }, () => {
  let bikes: FakeBikes;

  test.beforeAll(async () => {
    bikes = await FakeBikes.connect();
  });

  test.afterAll(async () => {
    await bikes.disconnect();
  });

  test('a bike whose battery drops to 18 % can no longer be booked @BR12', async ({ page }) => {
    const operator = await tokenFor(OPERATOR);
    const guest = await guestWithStay(await tokenFor(MANAGER_PRAIA), HOTELS.praia.id);
    const { hub, codes } = await hubWithBatteries(operator, bikes, [25]);
    const [code] = codes;
    await openHub(page, guest, hub);
    await expect(page.getByRole('button', { name: `Unlock ${code}` })).toBeVisible();

    await bikes.dock(code, hub.id, 18);
    await expect.poll(async () => (await vehiclesAt(operator, hub.id))[0]?.batteryPct).toBe(18);
    await page.reload();
    await page.getByRole('tab', { name: new RegExp(`^${hub.name}`) }).click();

    await expect(page.getByRole('button', { name: `Unlock ${code}` })).toHaveCount(0);
    await expect(page.getByText('+1 unavailable')).toBeVisible();
  });
});
