import { expect, test, type Page } from '@playwright/test';
import { bikeStatus, tokenFor } from '../support/api';
import { FakeBikes } from '../support/bikes';
import { OPERATOR } from '../support/env';
import {
  newHub,
  registerBike,
  setVehicleStatus,
  unique,
  uniqueBikeCode,
  vehiclesAt,
} from '../support/guests';
import { expectNoSeriousAccessibilityViolations, logIn } from '../support/pages';

// RIA-91: the operator activates, deactivates and retires bikes from the fleet dashboard (vehicle
// lifecycle, CLAUDE.md "Required MVP"). Mirrors RIA-91-change-bike-state.feature, which checks the
// lifecycle rules against the API; here the operator uses the bike's actions menu. The
// "requirements" annotation links each result to the story in Xray.
const STORY = { type: 'requirements', description: 'RIA-91' };

async function actionsFor(page: Page, code: string): Promise<void> {
  await page.getByRole('searchbox', { name: 'Code or hub' }).fill(code);
  await page.getByRole('button', { name: `Actions for ${code}` }).click();
  await expect(page.getByRole('menu', { name: `Actions for ${code}` })).toBeVisible();
}

async function changeStatus(page: Page, code: string, status: string): Promise<void> {
  await actionsFor(page, code);
  const changeStatusItem = page.getByRole('menuitem', { name: 'Change status' });
  await expect(changeStatusItem).toBeEnabled();
  await changeStatusItem.click();
  await page
    .getByRole('menuitemradio', { name: status })
    .or(page.getByRole('menuitem', { name: status }))
    .click();
}

test.describe("Change a bike's state @RIA-91", { annotation: STORY }, () => {
  let bikes: FakeBikes;
  let operator: string;

  test.beforeAll(async () => {
    bikes = await FakeBikes.connect();
  });

  // Fresh for each test: an access token lasts 5 minutes (riaride-realm.json).
  test.beforeEach(async () => {
    operator = await tokenFor(OPERATOR);
  });

  test.afterAll(async () => {
    await bikes.disconnect();
  });

  async function dockedBike() {
    const hub = await newHub(operator, unique('E2E lifecycle'), 4);
    const bike = await registerBike(operator, hub.id, uniqueBikeCode());
    await bikes.dock(bike.code, hub.id, 80);
    await expect.poll(async () => (await vehiclesAt(operator, hub.id))[0]?.batteryPct).toBe(80);
    return { hub, bike };
  }

  test('the operator retires an available bike', async ({ page }) => {
    const { bike } = await dockedBike();
    await logIn(page, OPERATOR);

    await changeStatus(page, bike.code, 'Retired');

    await expect(page.getByText(`${bike.code} is now Retired.`)).toBeVisible();
  });

  test('the operator deactivates an available bike for maintenance', async ({ page }) => {
    const { hub, bike } = await dockedBike();
    await logIn(page, OPERATOR);

    await changeStatus(page, bike.code, 'Maintenance');

    await expect(page.getByText(`${bike.code} is now Maintenance.`)).toBeVisible();
    expect(await bikeStatus(operator, hub.id, bike.code)).toBe('MAINTENANCE');
  });

  test('the operator activates a bike that was deactivated', async ({ page }) => {
    const { hub, bike } = await dockedBike();
    await setVehicleStatus(operator, bike.id, 'MAINTENANCE');
    await logIn(page, OPERATOR);

    await changeStatus(page, bike.code, 'Available');

    await expect(page.getByText(`${bike.code} is now Available.`)).toBeVisible();
    expect(await bikeStatus(operator, hub.id, bike.code)).toBe('AVAILABLE');
  });

  test('the operator opens a ticket from the bike actions', async ({ page }) => {
    const { hub, bike } = await dockedBike();
    await logIn(page, OPERATOR);
    await actionsFor(page, bike.code);

    await page.getByRole('menuitem', { name: 'Open a ticket' }).click();
    await page.getByLabel('Fault').fill('Rear light broken');
    await page.getByRole('button', { name: 'Open ticket' }).click();

    await expect(page.getByRole('status')).toContainText(`Ticket opened for ${bike.code}.`);
    expect(await bikeStatus(operator, hub.id, bike.code)).toBe('MAINTENANCE');
  });

  test('the bike actions menu has no serious accessibility violation', async ({ page }) => {
    const { bike } = await dockedBike();
    await logIn(page, OPERATOR);
    await actionsFor(page, bike.code);

    await expectNoSeriousAccessibilityViolations(page);
  });
});
