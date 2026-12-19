import { expect, test, type Page } from '@playwright/test';
import { tokenFor } from '../support/api';
import { FakeBikes } from '../support/bikes';
import { OPERATOR } from '../support/env';
import { newHub, registerBike, unique, uniqueBikeCode, vehiclesAt } from '../support/guests';
import { expectNoSeriousAccessibilityViolations, logIn } from '../support/pages';

// RIA-91 / #329: the operator moves a docked bike to another hub with a free slot from the fleet
// table actions menu. Mirrors RIA-133-relocate-bike.feature against the real UI and API.
const STORY = { type: 'requirements', description: 'RIA-91' };

async function openActions(page: Page, code: string): Promise<void> {
  await page.getByRole('searchbox', { name: 'Code or hub' }).fill(code);
  await page.getByRole('button', { name: `Actions for ${code}` }).click();
  await expect(page.getByRole('menu', { name: `Actions for ${code}` })).toBeVisible();
}

test.describe('Move a bike between hubs @RIA-91', { annotation: STORY }, () => {
  let bikes: FakeBikes;
  let operator: string;

  test.beforeAll(async () => {
    bikes = await FakeBikes.connect();
  });

  test.beforeEach(async () => {
    operator = await tokenFor(OPERATOR);
  });

  test.afterAll(async () => {
    await bikes.disconnect();
  });

  test('the operator moves an available bike to another hub with a free slot', async ({ page }) => {
    const origin = await newHub(operator, unique('E2E move from'), 2);
    const destination = await newHub(operator, unique('E2E move to'), 2);
    const bike = await registerBike(operator, origin.id, uniqueBikeCode());
    await bikes.dock(bike.code, origin.id, 85);
    await expect.poll(async () => (await vehiclesAt(operator, origin.id))[0]?.batteryPct).toBe(85);

    await logIn(page, OPERATOR);
    await openActions(page, bike.code);
    await page.getByRole('menuitem', { name: 'Move bike' }).click();

    const sheet = page.getByRole('dialog', { name: `Move ${bike.code}` });
    await expect(sheet).toBeVisible();
    await expect(sheet.getByText(`Currently at ${origin.name}.`)).toBeVisible();
    await sheet.getByLabel('Destination hub').selectOption(destination.id);

    await expectNoSeriousAccessibilityViolations(page);

    await sheet.getByRole('button', { name: 'Move bike' }).click();

    await expect(page.getByText(`${bike.code} moved to ${destination.name}.`)).toBeVisible();
    await expect.poll(async () => (await vehiclesAt(operator, destination.id)).map((v) => v.code)).toContain(
      bike.code,
    );
    await expect.poll(async () => (await vehiclesAt(operator, origin.id)).map((v) => v.code)).not.toContain(
      bike.code,
    );
  });
});
