import { expect, test } from '@playwright/test';
import { bikeStatus, tokenFor } from '../support/api';
import { FakeBikes } from '../support/bikes';
import { OPERATOR } from '../support/env';
import { endTrip, trip as tripOf, vehiclesAt } from '../support/guests';
import { logIn } from '../support/pages';
import { riderWithPass, stationWithBikes, tripInProgress } from '../support/trips';

// RIA-92: "A bike in use moves to maintenance only when its trip ends"
// (RIA-92-open-maintenance-ticket.feature). The operator opens the ticket in the web UI while a
// guest rides the bike; the guest's trip goes on, and the bike goes to maintenance when it is
// returned. Needs a Stripe test key for the guest's pass. The "requirements" annotation links the
// result to the story in Xray.
const STORY = { type: 'requirements', description: 'RIA-92' };

test.describe('Open a maintenance ticket for a bike in use @RIA-92', { annotation: STORY }, () => {
  test('a bike in use moves to maintenance only when its trip ends', async ({ page }) => {
    const bikes = await FakeBikes.connect();
    try {
      const rider = await riderWithPass();
      const { hub, codes } = await stationWithBikes(bikes, 4, [80]);
      const [code] = codes;
      const trip = await tripInProgress(rider, code);
      await logIn(page, OPERATOR);
      await page.getByRole('link', { name: 'Maintenance tickets' }).click();

      const form = page.getByRole('region', { name: 'Open a ticket' });
      await form.getByLabel('Bike code').fill(code);
      await form.getByLabel('Fault').fill('Front brake squeaks');
      await form.getByRole('button', { name: 'Open ticket' }).click();

      const status = page.getByRole('status');
      await expect(status).toContainText(`Ticket opened for ${code}.`);
      await expect(status).toContainText(
        'The bike is on a trip: it moves to maintenance when the trip ends.',
      );
      // Still on its trip: the ticket does not take the bike from the guest.
      const operator = await tokenFor(OPERATOR);
      expect((await vehiclesAt(operator, hub.id)).map((v) => v.code)).not.toContain(code);
      expect((await tripOf(rider.token, trip.id)).status).toBe('IN_USE');

      await endTrip(rider.token, trip.id, hub.id);
      await expect
        .poll(async () => bikeStatus(await tokenFor(OPERATOR), hub.id, code))
        .toBe('MAINTENANCE');
    } finally {
      await bikes.disconnect();
    }
  });
});
