import { expect, test } from '@playwright/test';
import { FakeBikes } from '../support/bikes';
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
      const sent = Date.now();

      await expect(async () => {
        await page.reload();
        await page.getByRole('searchbox', { name: 'Code or hub' }).fill(code);
        await expect(row).toContainText('64 %', { timeout: 500 });
      }).toPass({ timeout: TELEMETRY_SLA_MS });
      expect(Date.now() - sent).toBeLessThan(TELEMETRY_SLA_MS);
      await expect(row).toContainText(hub.name);
    } finally {
      await bikes.disconnect();
    }
  });
});
