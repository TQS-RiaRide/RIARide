import { expect, test } from '@playwright/test';
import { tokenFor } from '../support/api';
import { FakeBikes } from '../support/bikes';
import { vehiclesAt } from '../support/guests';
import { OPERATOR } from '../support/env';
import { logIn } from '../support/pages';
import { stationWithBikes } from '../support/trips';

// RIA-58: a telemetry reading updates the bike's state in less than 5 seconds. Mirrors
// RIA-58-receive-telemetry.feature (@wip in Cucumber); here the reading goes over MQTT, as the
// simulator sends it, and the operator opens the fleet dashboard. The dashboard itself refreshes
// on its own about every 15 s, so the test opens it again rather than waiting for that refresh.
// The "requirements" annotation links each result to the story in Xray.
const STORY = { type: 'requirements', description: 'RIA-58' };

/** The platform's target for a reading to show (story RIA-58). */
const TELEMETRY_SLA_MS = 5_000;

test.describe('Receive telemetry from the simulator @RIA-58', { annotation: STORY }, () => {
  test("a telemetry reading updates the bike's battery on the fleet dashboard within 5 seconds", async ({
    page,
  }) => {
    const bikes = await FakeBikes.connect();
    try {
      const { hub, codes } = await stationWithBikes(bikes, 4, [80]);
      const [code] = codes;
      await logIn(page, OPERATOR);
      await page.getByRole('searchbox', { name: 'Code or hub' }).fill(code);
      const row = page.getByRole('row', { name: new RegExp(`^${code} `) });
      await expect(row).toContainText('80 %');

      await bikes.dock(code, hub.id, 64);

      // The platform's state within 5 s, then the dashboard shows it once opened again.
      const operator = await tokenFor(OPERATOR);
      await expect
        .poll(async () => (await vehiclesAt(operator, hub.id))[0]?.batteryPct, {
          timeout: TELEMETRY_SLA_MS,
        })
        .toBe(64);
      await page.reload();
      await page.getByRole('searchbox', { name: 'Code or hub' }).fill(code);
      await expect(row).toContainText('64 %');
      await expect(row).toContainText(hub.name);
    } finally {
      await bikes.disconnect();
    }
  });
});
