import { expect, test, type Page } from '@playwright/test';
import { tokenFor } from '../support/api';
import { FakeBikes } from '../support/bikes';
import { OPERATOR } from '../support/env';
import { setVehicleStatus, unique, registerBike } from '../support/guests';
import { expectNoSeriousAccessibilityViolations, logIn, switchLanguage } from '../support/pages';
import { riderWithPass, stationWithBikes, tripInProgress } from '../support/trips';

// RIA-1139 (story RIA-120): the fleet dashboard lists every registered bike, also the ones at no
// hub: a bike on a trip and a retired one. The "requirements" annotation links each result to the
// story in Xray.
const STORY = { type: 'requirements', description: 'RIA-120' };

function row(page: Page, code: string) {
  return page
    .getByRole('region', { name: /^(Bikes|Bicicletas)/ })
    .getByRole('row')
    .filter({ has: page.getByRole('rowheader', { name: code }) });
}

test.describe('Fleet dashboard: bikes without a hub @RIA-120', { annotation: STORY }, () => {
  test('the operator still sees a bike on a trip and a retired bike', async ({ page }) => {
    const bikes = await FakeBikes.connect();
    try {
      const rider = await riderWithPass();
      const { hub, codes } = await stationWithBikes(bikes, 4, [80]);
      const operator = await tokenFor(OPERATOR);
      const retired = await registerBike(operator, hub.id, unique('EB'));
      await setVehicleStatus(operator, retired.id, 'RETIRED');
      await tripInProgress(rider, codes[0]);

      await logIn(page, OPERATOR);
      const search = page.getByRole('searchbox', { name: 'Code or hub' });

      await search.fill(codes[0]);
      await expect(row(page, codes[0])).toContainText('On a trip');
      await expect(row(page, codes[0])).toContainText('In use');
      await expect(row(page, codes[0])).toContainText(/80\s*%/);
      await expect(
        page.getByRole('toolbar', { name: 'Filter bikes' }).getByRole('button', {
          name: /^In use/,
        }),
      ).toBeEnabled();

      await search.fill(retired.code);
      await expect(row(page, retired.code)).toContainText('No hub');
      await expect(row(page, retired.code)).toContainText('Retired');

      // Neither takes a slot at the hub they left.
      await expect(
        page.getByRole('region', { name: 'Hub occupancy' }).getByRole('button', {
          name: new RegExp(`^${hub.name} .*0 of 4 slots taken$`),
        }),
      ).toBeVisible();
      await expectNoSeriousAccessibilityViolations(page);

      await switchLanguage(page, 'pt');
      await expect(row(page, retired.code)).toContainText('Sem hub');
    } finally {
      await bikes.disconnect();
    }
  });
});
