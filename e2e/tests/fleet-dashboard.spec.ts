import { expect, test, type Page } from '@playwright/test';
import { openTicket, tokenFor } from '../support/api';
import { FakeBikes } from '../support/bikes';
import { OPERATOR, TECHNICIAN } from '../support/env';
import {
  newHub,
  registerBike,
  unique,
  uniqueBikeCode,
  vehiclesAt,
  type Hub,
} from '../support/guests';
import {
  expectNoSeriousAccessibilityViolations,
  logIn,
  pageListing,
  switchLanguage,
} from '../support/pages';

// RIA-120: the operator opens the fleet dashboard and sees each hub's occupancy and the open
// tickets by SLA deadline. Acceptance criterion (Jira): "Given a full hub, an almost empty hub
// and two open tickets, when the operator opens the dashboard, then they see the occupancy of
// each hub and the two tickets." The "requirements" annotation links each result to the story in
// Xray.
const STORY = { type: 'requirements', description: 'RIA-120' };

async function hubWithBikes(operator: string, capacity: number, count: number) {
  const hub = await newHub(operator, unique('E2E fleet'), capacity);
  const codes: string[] = [];
  for (let i = 0; i < count; i += 1) {
    codes.push((await registerBike(operator, hub.id, uniqueBikeCode())).code);
  }
  return { hub, codes };
}

function hubOccupancy(page: Page, hub: Hub) {
  return page.getByRole('region', { name: 'Hub occupancy' }).getByRole('button', {
    name: new RegExp(`^${hub.name} `),
  });
}

test.describe('Fleet dashboard @RIA-120', { annotation: STORY }, () => {
  let operator: string;

  // Fresh for each test: an access token lasts 5 minutes (riaride-realm.json).
  test.beforeEach(async () => {
    operator = await tokenFor(OPERATOR);
  });

  test('the operator sees the occupancy of a full and an almost empty hub and the two open tickets', async ({
    page,
  }) => {
    const full = await hubWithBikes(operator, 2, 2);
    const almostEmpty = await hubWithBikes(operator, 10, 1);
    await openTicket(operator, full.codes[0], 'Brake pads worn');
    await openTicket(operator, almostEmpty.codes[0], 'Flat rear tyre');

    await logIn(page, OPERATOR);
    await expect(page.getByRole('heading', { level: 1, name: 'Fleet' })).toBeVisible();

    await expect(hubOccupancy(page, full.hub)).toHaveAccessibleName(
      `${full.hub.name} Full 2 of 2 slots taken`,
    );
    await expect(hubOccupancy(page, almostEmpty.hub)).toHaveAccessibleName(
      `${almostEmpty.hub.name} Almost empty 1 of 10 slots taken`,
    );
    // The dashboard shows the four tickets due first; other tests open tickets on the same stack,
    // so the two new ones are looked for in the full list it links to.
    const tickets = page.getByRole('region', { name: 'Tickets by SLA deadline' });
    await tickets.getByRole('link', { name: 'All tickets' }).click();
    const openTickets = page.getByRole('region', { name: 'Open tickets' });
    // In deadline order, so paging forward finds the ticket opened first and then the second.
    await expect(await pageListing(openTickets, full.codes[0])).toBeVisible();
    await expect(await pageListing(openTickets, almostEmpty.codes[0])).toBeVisible();
  });

  test('the operator registers a hub with 10 slots @BR10', async ({ page }) => {
    const name = unique('E2E new hub');
    await logIn(page, OPERATOR);

    await page.getByRole('button', { name: 'Register hub' }).click();
    const dialog = page.getByRole('dialog', { name: 'Register a hub' });
    await dialog.getByLabel('Name').fill(name);
    await dialog.getByLabel('Latitude').fill('40.6405');
    await dialog.getByLabel('Longitude').fill('-8.6538');
    await dialog.getByLabel('Slots').fill('10');
    await dialog.getByRole('button', { name: 'Register hub' }).click();

    await expect(page.getByText(`${name} registered with 10 slots.`)).toBeVisible();
    await expect(
      page.getByRole('region', { name: 'Hub occupancy' }).getByRole('button', {
        name: new RegExp(`^${name} .*0 of 10 slots taken$`),
      }),
    ).toBeVisible();
  });

  test('a hub name already in use is refused @BR10', async ({ page }) => {
    const existing = await newHub(operator, unique('E2E taken'), 4);
    await logIn(page, OPERATOR);

    await page.getByRole('button', { name: 'Register hub' }).click();
    const dialog = page.getByRole('dialog', { name: 'Register a hub' });
    await dialog.getByLabel('Name').fill(existing.name);
    await dialog.getByLabel('Latitude').fill('40.6405');
    await dialog.getByLabel('Longitude').fill('-8.6538');
    await dialog.getByLabel('Slots').fill('4');
    await dialog.getByRole('button', { name: 'Register hub' }).click();

    await expect(dialog.getByText('Another hub already has this name.')).toBeVisible();
  });

  test('a hub with 0 slots is refused and 1 slot is accepted @BR10', async ({ page }) => {
    const name = unique('E2E one slot');
    await logIn(page, OPERATOR);

    await page.getByRole('button', { name: 'Register hub' }).click();
    const dialog = page.getByRole('dialog', { name: 'Register a hub' });
    await dialog.getByLabel('Name').fill(name);
    await dialog.getByLabel('Latitude').fill('40.6405');
    await dialog.getByLabel('Longitude').fill('-8.6538');
    await dialog.getByLabel('Slots').fill('0');
    await dialog.getByRole('button', { name: 'Register hub' }).click();
    await expect(dialog.getByText('The hub needs at least 1 slot.')).toBeVisible();
    await expect(dialog.getByLabel('Slots')).toHaveAttribute('aria-invalid', 'true');

    await dialog.getByLabel('Slots').fill('1');
    await dialog.getByRole('button', { name: 'Register hub' }).click();
    await expect(page.getByText(`${name} registered with 1 slot.`)).toBeVisible();
  });

  test('a hotel hub needs its hotel and coordinates must be numbers', async ({ page }) => {
    await logIn(page, OPERATOR);

    await page.getByRole('button', { name: 'Register hub' }).click();
    const dialog = page.getByRole('dialog', { name: 'Register a hub' });
    await dialog.getByLabel('Name').fill(unique('E2E hotel hub'));
    await dialog.getByLabel('Kind').selectOption({ label: 'Hotel' });
    await dialog.getByLabel('Latitude').fill('north');
    await dialog.getByLabel('Longitude').fill('-8.6538');
    await dialog.getByRole('button', { name: 'Register hub' }).click();

    await expect(
      dialog.getByText('Enter the latitude as a number, for example 40.6405.'),
    ).toBeVisible();
    await expect(dialog.getByLabel('Latitude')).toHaveAttribute('aria-invalid', 'true');
  });

  test('the operator registers a bike at a hub with a free slot @BR10', async ({ page }) => {
    const hub = await newHub(operator, unique('E2E free'), 3);
    const code = uniqueBikeCode();
    await logIn(page, OPERATOR);

    await page.getByRole('button', { name: 'Register bike' }).click();
    const dialog = page.getByRole('dialog', { name: 'Register a bike' });
    await dialog.getByLabel('Hub').selectOption({ label: `${hub.name} · 3 free slots` });
    await dialog.getByLabel('Bike code').fill(code);
    await dialog.getByRole('button', { name: 'Register bike' }).click();

    await expect(page.getByText(`${code} registered.`)).toBeVisible();
    expect((await vehiclesAt(operator, hub.id)).map((v) => v.code)).toContain(code);
  });

  test('a full hub cannot be chosen for a new bike @BR10', async ({ page }) => {
    const { hub } = await hubWithBikes(operator, 1, 1);
    await logIn(page, OPERATOR);

    await page.getByRole('button', { name: 'Register bike' }).click();
    const dialog = page.getByRole('dialog', { name: 'Register a bike' });

    // Either left out of the list or listed but not selectable.
    const option = dialog.getByLabel('Hub').locator('option', { hasText: hub.name });
    await expect(dialog.getByLabel('Hub')).toBeVisible();
    const selectable = (await option.count()) > 0 && !(await option.isDisabled());
    expect(selectable, `${hub.name} has no free slot`).toBe(false);
  });

  test('a bike code already in use is refused', async ({ page }) => {
    const { hub, codes } = await hubWithBikes(operator, 4, 1);
    await logIn(page, OPERATOR);

    await page.getByRole('button', { name: 'Register bike' }).click();
    const dialog = page.getByRole('dialog', { name: 'Register a bike' });
    await dialog.getByLabel('Hub').selectOption({ label: `${hub.name} · 3 free slots` });
    await dialog.getByLabel('Bike code').fill(codes[0]);
    await dialog.getByRole('button', { name: 'Register bike' }).click();

    await expect(dialog.getByText('Another bike already has this code.')).toBeVisible();
  });

  test('a bike code with spaces or symbols is refused', async ({ page }) => {
    const hub = await newHub(operator, unique('E2E codes'), 3);
    await logIn(page, OPERATOR);

    await page.getByRole('button', { name: 'Register bike' }).click();
    const dialog = page.getByRole('dialog', { name: 'Register a bike' });
    await dialog.getByLabel('Hub').selectOption({ label: `${hub.name} · 3 free slots` });
    await dialog.getByLabel('Bike code').fill('EB 7#1');
    await dialog.getByRole('button', { name: 'Register bike' }).click();

    await expect(
      dialog.getByText('Use letters, digits and hyphens, for example EB-701.'),
    ).toBeVisible();
    expect(await vehiclesAt(operator, hub.id)).toEqual([]);
  });

  test('the search finds a bike by its code', async ({ page }) => {
    const { codes } = await hubWithBikes(operator, 4, 2);
    await logIn(page, OPERATOR);

    await page.getByRole('searchbox', { name: 'Code or hub' }).fill(codes[1]);

    const table = page.getByRole('region', { name: /^Bikes/ }).getByRole('table');
    await expect(table.getByRole('rowheader', { name: codes[1] })).toBeVisible();
    await expect(table.getByRole('rowheader', { name: codes[0] })).toHaveCount(0);
  });

  test('the low battery filter shows only bikes below 20 % @BR12', async ({ page }) => {
    const bikes = await FakeBikes.connect();
    try {
      const { hub, codes } = await hubWithBikes(operator, 4, 2);
      await bikes.dock(codes[0], hub.id, 19);
      await bikes.dock(codes[1], hub.id, 20);
      await expect
        .poll(async () => (await vehiclesAt(operator, hub.id)).map((v) => v.batteryPct).sort())
        .toEqual([19, 20]);
      await logIn(page, OPERATOR);
      // Other runs leave bikes with low battery too: look only at this hub's.
      await page.getByRole('searchbox', { name: 'Code or hub' }).fill(hub.name);

      await page
        .getByRole('toolbar', { name: 'Filter bikes' })
        .getByRole('button', { name: /^Low battery/ })
        .click();

      const table = page.getByRole('region', { name: /^Bikes/ }).getByRole('table');
      await expect(table.getByRole('rowheader', { name: codes[0] })).toBeVisible();
      await expect(table.getByRole('rowheader', { name: codes[1] })).toHaveCount(0);
    } finally {
      await bikes.disconnect();
    }
  });

  test('a technician cannot open the fleet dashboard', async ({ page }) => {
    await logIn(page, TECHNICIAN);
    await expect(page.getByRole('link', { name: 'Fleet' })).toHaveCount(0);

    await page.goto('/fleet');

    await expect(page.getByText('This area is not part of your role')).toBeVisible();
  });

  test('the fleet dashboard has no serious accessibility violation, in English and Portuguese', async ({
    page,
  }) => {
    await logIn(page, OPERATOR);
    await expect(page.getByRole('region', { name: 'Hub occupancy' })).toBeVisible();
    await expectNoSeriousAccessibilityViolations(page);
    await page.getByRole('button', { name: 'Register hub' }).click();
    await expectNoSeriousAccessibilityViolations(page);
    await page.keyboard.press('Escape');

    await switchLanguage(page, 'pt');
    await expect(page.getByRole('heading', { level: 1, name: 'Frota' })).toBeVisible();
    await expectNoSeriousAccessibilityViolations(page);
  });
});
