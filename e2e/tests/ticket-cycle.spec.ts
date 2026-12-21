import { expect, test } from '@playwright/test';
import { bikeStatus, tokenFor } from '../support/api';
import { FakeBikes } from '../support/bikes';
import { OPERATOR, TECHNICIAN } from '../support/env';
import { logIn, pageListing } from '../support/pages';
import { riderWithPass, stationWithBikes } from '../support/trips';

// QA Manual 5.3, the staff chain from the operator's sheet to the guest's booking: the operator
// opens a ticket in the web UI (RIA-92), assigns it (RIA-93), the technician closes it (RIA-94),
// and the bike, out of service until then, can be booked by a guest again (BR11). Each step has
// its own spec; this one proves the steps hand over to each other across three people and
// browsers. The "requirements" annotation links the result to the first story in Xray.
const STORY = { type: 'requirements', description: 'RIA-92' };
const TECHNICIAN_NAME = 'Sara Lopes';

test.describe('Ticket cycle from fault to a bookable bike @RIA-92', { annotation: STORY }, () => {
  test('an opened, assigned and closed ticket gives the bike back to the guests', async ({
    page,
    browser,
  }) => {
    const bikes = await FakeBikes.connect();
    try {
      const { hub, codes } = await stationWithBikes(bikes, 4, [80]);
      const [code] = codes;
      const operator = await tokenFor(OPERATOR);

      // The operator opens the ticket: the bike leaves service at once.
      await logIn(page, OPERATOR);
      await page.getByRole('link', { name: 'Maintenance tickets' }).click();
      const form = page.getByRole('region', { name: 'Open a ticket' });
      await form.getByLabel('Bike code').fill(code);
      await form.getByLabel('Fault').fill('Brake lever does not return');
      await form.getByRole('button', { name: 'Open ticket' }).click();
      await expect(page.getByRole('status')).toContainText(`Ticket opened for ${code}.`);
      expect(await bikeStatus(operator, hub.id, code)).toBe('MAINTENANCE');

      // The operator assigns it to the technician.
      const row = await pageListing(page.getByRole('region', { name: 'Open tickets' }), code);
      await row.getByLabel(`Technician for ${code}`).selectOption({ label: TECHNICIAN_NAME });
      await expect(page.getByText(`${code} assigned to ${TECHNICIAN_NAME}.`)).toBeVisible();

      // A guest cannot book a bike that is being repaired.
      const guestContext = await browser.newContext();
      const guestPage = await guestContext.newPage();
      const rider = await riderWithPass();
      await logIn(guestPage, rider.guest.email, rider.guest.password);
      await guestPage.getByRole('tab', { name: new RegExp(`^${hub.name}`) }).click();
      await expect(
        guestPage.getByRole('button', { name: new RegExp(`^Book ${code}`) }),
      ).toHaveCount(0);

      // The technician repairs and closes it.
      const technicianContext = await browser.newContext();
      const technicianPage = await technicianContext.newPage();
      await logIn(technicianPage, TECHNICIAN);
      await technicianPage.getByRole('link', { name: 'Maintenance tickets' }).click();
      await pageListing(technicianPage.getByRole('region', { name: 'My open tickets' }), code);
      await technicianPage.getByRole('button', { name: `Close ticket for ${code}` }).click();
      await technicianPage.getByRole('button', { name: 'Confirm close' }).click();
      await expect(technicianPage.getByRole('status').filter({ hasText: 'closed' })).toContainText(
        `Ticket for ${code} closed. The bike is available again.`,
      );
      await technicianContext.close();
      expect(await bikeStatus(operator, hub.id, code)).toBe('AVAILABLE');

      // The guest books it now.
      await guestPage.reload();
      await guestPage.getByRole('tab', { name: new RegExp(`^${hub.name}`) }).click();
      await guestPage.getByRole('button', { name: new RegExp(`^Book ${code}`) }).click();
      await expect(guestPage.getByText(new RegExp(`${code}[\\s\\S]*15 min`))).toBeVisible();
      await guestContext.close();
    } finally {
      await bikes.disconnect();
    }
  });
});
