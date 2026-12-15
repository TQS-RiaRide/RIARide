import { expect, test } from '@playwright/test';
import { tokenFor } from '../support/api';
import { FakeBikes } from '../support/bikes';
import { MANAGER_PRAIA, OPERATOR } from '../support/env';
import { HOTELS, guestWithStay } from '../support/guests';
import { expectNoSeriousAccessibilityViolations, logIn, switchLanguage } from '../support/pages';
import { stationWithBikes } from '../support/trips';

// RIA-1150: the hubs on a schematic map, with the same information as a list. Guests see the bikes
// they can book and the free slots; operators see the occupancy. The "requirements" annotation
// links each result to the story in Xray.
const MAP = { type: 'requirements', description: 'RIA-1150' };

test.describe('Hubs and bikes on a map @RIA-1150', { annotation: MAP }, () => {
  let bikes: FakeBikes;

  test.beforeAll(async () => {
    bikes = await FakeBikes.connect();
  });

  test.afterAll(async () => {
    await bikes.disconnect();
  });

  test('a guest picks a station with the keyboard, on a small phone', async ({ page }) => {
    await page.setViewportSize({ width: 360, height: 740 });
    // One bike to book and one below 20 % (BR12), in a station of four.
    const { hub } = await stationWithBikes(bikes, 4, [80, 10]);
    const guest = await guestWithStay(await tokenFor(MANAGER_PRAIA), HOTELS.praia.id);
    await logIn(page, guest.email, guest.password);

    await page.getByRole('link', { name: 'Map', exact: true }).click();

    const map = page.getByRole('group', { name: 'Map of stations' });
    await expect(
      map.getByRole('link', { name: `${hub.name}: 1 bike available, 2 free slots` }),
    ).toBeVisible();
    const overflow = await page.evaluate(
      () => document.documentElement.scrollWidth - document.documentElement.clientWidth,
    );
    expect(overflow).toBeLessThanOrEqual(0);
    await expectNoSeriousAccessibilityViolations(page);

    await switchLanguage(page, 'pt');
    await expect(page.getByRole('group', { name: 'Mapa das estações' })).toBeVisible();
    await expectNoSeriousAccessibilityViolations(page);

    const entry = page
      .getByRole('list', { name: 'Todas as estações' })
      .getByRole('link', { name: new RegExp(hub.name) });
    await entry.focus();
    await page.keyboard.press('Enter');

    await expect(page.getByRole('tab', { name: new RegExp(`^${hub.name}`) })).toHaveAttribute(
      'aria-selected',
      'true',
    );
  });

  test('an operator sees the occupancy of a hub on the map', async ({ page }) => {
    const { hub } = await stationWithBikes(bikes, 4, [80, 10]);
    await logIn(page, OPERATOR);

    const map = page.getByRole('group', { name: 'Map of hubs and their occupancy' });
    const marker = map.getByRole('link', { name: `${hub.name}: 2 of 4 slots occupied` });
    await marker.focus();
    await page.keyboard.press('Enter');

    await expect(marker).toHaveAttribute('aria-current', 'true');
    await expectNoSeriousAccessibilityViolations(page);
  });
});
