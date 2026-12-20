import { expect, test } from '@playwright/test';
import { tokenFor } from '../support/api';
import { MANAGER_PRAIA, OPERATOR } from '../support/env';
import { HOTELS, newHub, unique, type Hub } from '../support/guests';
import { expectNoSeriousAccessibilityViolations, logIn } from '../support/pages';

// RIA-1149: an operator renames and removes a hub; a hotel manager edits and deletes a route of
// their hotel. Mirrors RIA-1149-edit-hubs-and-routes.feature; the refusals of another hotel's
// manager are covered by the API tests, as the page offers no button for them.
const STORY = { type: 'requirements', description: 'RIA-1149' };

test.describe('Edit and remove hubs and routes @RIA-1149', { annotation: STORY }, () => {
  let hotelHub: Hub;
  let spot: Hub;
  let spare: Hub;

  test.beforeAll(async () => {
    const operator = await tokenFor(OPERATOR);
    hotelHub = await newHub(operator, unique('E2E Marés Praia'), 6, undefined, HOTELS.praia.name);
    spot = await newHub(operator, unique('E2E Miradouro'), 6);
    spare = await newHub(operator, unique('E2E Vazio'), 6);
  });

  test('the operator renames an empty hub and removes it', async ({ page }) => {
    const renamed = unique('E2E Renomeado');
    await logIn(page, OPERATOR);
    await page.getByRole('button', { name: 'Manage hubs' }).click();
    const sheet = page.getByRole('dialog', { name: 'Manage hubs' });

    await sheet.getByRole('button', { name: `Edit ${spare.name}` }).click();
    await sheet.getByLabel('Name').fill(renamed);
    await sheet.getByRole('button', { name: 'Save changes' }).click();
    await expect(sheet.getByRole('button', { name: `Edit ${renamed}` })).toBeVisible();
    await expectNoSeriousAccessibilityViolations(page);

    await sheet.getByRole('button', { name: `Remove ${renamed}` }).click();
    await sheet.getByRole('button', { name: 'Remove hub' }).click();

    await expect(sheet.getByRole('button', { name: `Edit ${renamed}` })).toHaveCount(0);
  });

  test('the hotel manager edits a route of their hotel and deletes it', async ({ page }) => {
    const name = unique('Ria curta');
    const renamed = unique('Ria longa');
    await logIn(page, MANAGER_PRAIA);
    await page
      .getByRole('navigation', { name: 'Sections' })
      .getByRole('link', { name: 'Routes' })
      .click();
    const panel = page.getByRole('region', { name: 'Suggested routes' });
    await panel.getByLabel('Route name').fill(name);
    await panel.getByLabel('Starts and ends at').selectOption({ label: hotelHub.name });
    await panel.getByLabel('Stop 1', { exact: true }).selectOption({ label: spot.name });
    await panel.getByRole('button', { name: 'Publish route' }).click();

    await panel.getByRole('button', { name: `Edit route ${name}` }).click();
    await panel.getByLabel('Route name').fill(renamed);
    await panel.getByRole('button', { name: 'Save changes' }).click();
    await expect(panel.getByText(`Route “${renamed}” saved.`)).toBeVisible();
    await expectNoSeriousAccessibilityViolations(page);

    await panel.getByRole('button', { name: `Delete route ${renamed}` }).click();
    await panel.getByRole('button', { name: 'Delete route', exact: true }).click();

    await expect(panel.getByRole('button', { name: `Edit route ${renamed}` })).toHaveCount(0);
  });
});
