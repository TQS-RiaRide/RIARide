import { expect, test, type Page } from '@playwright/test';
import { call, closeTicket, subjectOf, tokenFor } from '../support/api';
import { OPERATOR, TECHNICIAN } from '../support/env';
import { FakeBikes } from '../support/bikes';
import {
  expectNoSeriousAccessibilityViolations,
  logIn,
  pageListing,
  switchLanguage,
} from '../support/pages';
import { rideInUi, riderWithPass, stationWithBikes } from '../support/trips';

// RIA-3830: the guest reports a problem with the bike of their trip while riding (or within 30 min
// after ending it). The submit button stays disabled for an empty or whitespace-only description;
// submitting opens a maintenance ticket linked to that bike that the operator sees; a second report
// on the same trip is refused with an inline error. Needs a Stripe test key for the pass. The
// "requirements" annotation links each result to the story in Xray.
const STORY = { type: 'requirements', description: 'RIA-3830' };

interface TicketSummary {
  id: string;
  vehicleCode: string;
  description: string;
}

function problemDialog(page: Page) {
  return page.getByRole('dialog', { name: 'Report a problem' });
}

async function closeTicketForBike(bikeCode: string): Promise<void> {
  const operator = await tokenFor(OPERATOR);
  const technician = await tokenFor(TECHNICIAN);
  const tickets = (await call(operator, 'GET', '/api/v1/tickets')) as TicketSummary[];
  const ticket = tickets.find((item) => item.vehicleCode === bikeCode);
  if (!ticket) return;
  await call(operator, 'PUT', `/api/v1/tickets/${ticket.id}/technician`, {
    technicianId: subjectOf(technician),
  });
  await closeTicket(technician, ticket.id);
}

test.describe('Report a problem with a trip bike @RIA-3830', { annotation: STORY }, () => {
  let bikes: FakeBikes;

  test.beforeAll(async () => {
    bikes = await FakeBikes.connect();
  });

  test.afterAll(async () => {
    await bikes.disconnect();
  });

  test('keeps the send button disabled when the description is empty or whitespace', async ({
    page,
  }) => {
    const rider = await riderWithPass();
    const station = await stationWithBikes(bikes, 4, [80]);
    await logIn(page, rider.guest.email, rider.guest.password);
    await rideInUi(page, station.hub, station.codes[0]);

    await page.getByRole('button', { name: 'Report a problem' }).click();
    const dialog = problemDialog(page);
    await expect(dialog).toBeVisible();

    const submit = dialog.getByRole('button', { name: 'Send report' });
    await expect(submit).toBeDisabled();

    await dialog.getByLabel('What is wrong?').fill('   ');
    await expect(submit).toBeDisabled();
  });

  test('submits a report, rejects a duplicate, and shows the ticket to the operator', async ({
    page,
    browser,
  }) => {
    const rider = await riderWithPass();
    const station = await stationWithBikes(bikes, 4, [80]);
    const bikeCode = station.codes[0];
    const description = 'Rear brake squeals loudly';

    try {
      await logIn(page, rider.guest.email, rider.guest.password);
      await rideInUi(page, station.hub, bikeCode);

      await page.getByRole('button', { name: 'Report a problem' }).click();
      const dialog = problemDialog(page);
      await dialog.getByLabel('What is wrong?').fill(description);
      await dialog.getByRole('button', { name: 'Send report' }).click();

      await expect(dialog).toBeHidden();
      await expect(page.getByText('Thank you. The operator has your report.')).toBeVisible();

      // A second report on the same trip is refused inline while keeping the dialog open.
      await page.getByRole('button', { name: 'Report a problem' }).click();
      await expect(dialog).toBeVisible();
      await dialog.getByLabel('What is wrong?').fill('Second report attempt');
      await dialog.getByRole('button', { name: 'Send report' }).click();
      await expect(dialog.getByRole('alert')).toHaveText(
        'You already reported a problem with this trip. The operator has it.',
      );
      await expect(dialog).toBeVisible();

      // The operator sees the ticket in the open tickets list.
      const operatorContext = await browser.newContext();
      try {
        const operatorPage = await operatorContext.newPage();
        await logIn(operatorPage, OPERATOR);
        await operatorPage.getByRole('link', { name: 'Maintenance tickets' }).click();
        const list = operatorPage.getByRole('region', { name: 'Open tickets' });
        const row = await pageListing(list, bikeCode);
        await expect(row).toContainText(description);
      } finally {
        await operatorContext.close();
      }
    } finally {
      await closeTicketForBike(bikeCode);
    }
  });

  test('the report problem sheet has no serious accessibility violation, in English and Portuguese', async ({
    page,
  }) => {
    const rider = await riderWithPass();
    const station = await stationWithBikes(bikes, 4, [80]);
    await logIn(page, rider.guest.email, rider.guest.password);
    await rideInUi(page, station.hub, station.codes[0]);

    await page.getByRole('button', { name: 'Report a problem' }).click();
    await expect(problemDialog(page)).toBeVisible();
    await expectNoSeriousAccessibilityViolations(page);
    await problemDialog(page).getByRole('button', { name: 'Close' }).click();

    await switchLanguage(page, 'pt');
    await page.getByRole('button', { name: 'Comunicar um problema' }).click();
    await expect(page.getByRole('dialog', { name: 'Comunicar um problema' })).toBeVisible();
    await expectNoSeriousAccessibilityViolations(page);
  });
});
