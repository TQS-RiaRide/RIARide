import { expect, test, type Page } from '@playwright/test';
import { call, tokenFor } from '../support/api';
import { MANAGER_PRAIA, OPERATOR } from '../support/env';
import { HOTELS, newHub, unique } from '../support/guests';
import { logIn } from '../support/pages';

// RIA-96: the hotel manager sets the maximum trip duration and the hub capacity in the hotel
// backoffice (CLAUDE.md "Required MVP": "Hotel backoffice: rules of use, hub capacity"). The
// overtime and capacity rules themselves are in RIA-96-usage-rules.feature (Cucumber, fixed
// clock). The UI text is not in the locales yet, so the controls are found by what they set; the
// values are read back through GET /api/v1/usage-rules and GET /api/v1/hubs. The rules are shared
// by every test, so the test puts the original duration back, and runs alone, after the others
// (playwright.config.ts). The "requirements" annotation links each result to the story in Xray.
const STORY = { type: 'requirements', description: 'RIA-96' };

interface UsageRules {
  maxTripDurationMinutes: number;
}

function backoffice(page: Page) {
  return page.getByRole('main');
}

function rulesOfUse(page: Page) {
  return page.getByRole('region', { name: /rules of use/i });
}

test.describe('Set the rules of use @RIA-96', { annotation: STORY }, () => {
  test('the manager sets the maximum trip duration to 2 hours @BR7', async ({ page }) => {
    const manager = await tokenFor(MANAGER_PRAIA);
    const before = (await call(manager, 'GET', '/api/v1/usage-rules')) as UsageRules;
    await logIn(page, MANAGER_PRAIA);
    await page
      .getByRole('navigation', { name: 'Sections' })
      .getByRole('link', { name: 'Settings' })
      .click();

    try {
      await rulesOfUse(page)
        .getByLabel(/maximum trip duration/i)
        .fill('2');
      await rulesOfUse(page).getByRole('button', { name: 'Save', exact: true }).click();

      await expect
        .poll(
          async () =>
            ((await call(manager, 'GET', '/api/v1/usage-rules')) as UsageRules)
              .maxTripDurationMinutes,
        )
        .toBe(120);
    } finally {
      await call(manager, 'PUT', '/api/v1/usage-rules', {
        maxTripDurationMinutes: before.maxTripDurationMinutes,
      });
    }
  });

  test('the manager changes the capacity of a hub of their hotel @BR10', async ({ page }) => {
    const hub = await newHub(
      await tokenFor(OPERATOR),
      unique('E2E capacity'),
      10,
      { latitude: 40.6405, longitude: -8.7538 },
      HOTELS.praia.name,
    );
    await logIn(page, MANAGER_PRAIA);
    await page
      .getByRole('navigation', { name: 'Sections' })
      .getByRole('link', { name: 'Settings' })
      .click();

    const capacity = backoffice(page).getByLabel(`Capacity of ${hub.name}`, { exact: true });
    await capacity.fill('8');
    await backoffice(page)
      .getByRole('button', { name: `Save the capacity of ${hub.name}` })
      .click();

    const manager = await tokenFor(MANAGER_PRAIA);
    await expect
      .poll(async () => {
        const hubs = (await call(manager, 'GET', '/api/v1/hubs')) as {
          id: string;
          capacity: number;
        }[];
        return hubs.find((h) => h.id === hub.id)?.capacity;
      })
      .toBe(8);
  });
});
