import { expect, test, type Page } from '@playwright/test';
import { openTicket, tokenFor } from '../support/api';
import { OPERATOR, TECHNICIAN } from '../support/env';
import { newHub, registerBike, unique, uniqueBikeCode } from '../support/guests';
import {
  expectNoSeriousAccessibilityViolations,
  logIn,
  pageListing,
  switchLanguage,
} from '../support/pages';

// RIA-93: the operator gives an open ticket to a technician in the maintenance workspace, and the
// ticket appears in the technician's list. Mirrors RIA-93-assign-ticket.feature ("Assigned
// ticket appears in the technician's list", reassignment). The technician is the synthetic
// technician.rodaleve (Sara Lopes). The "requirements" annotation links each result to the story
// in Xray.
const STORY = { type: 'requirements', description: 'RIA-93' };

const TECHNICIAN_NAME = 'Sara Lopes';

async function bikeAtNewHub(operator: string): Promise<string> {
  const hub = await newHub(operator, unique('E2E tickets'), 4);
  return (await registerBike(operator, hub.id, uniqueBikeCode())).code;
}

async function openTicketInUi(page: Page, code: string): Promise<void> {
  const form = page.getByRole('region', { name: 'Open a ticket' });
  await form.getByLabel('Bike code').fill(code);
  await form.getByLabel('Fault').fill('Chain keeps slipping');
  await form.getByRole('button', { name: 'Open ticket' }).click();
  await expect(page.getByRole('status')).toContainText(`Ticket opened for ${code}.`);
}

function openTickets(page: Page) {
  return page.getByRole('region', { name: 'Open tickets' });
}

test.describe('Assign a ticket to a technician @RIA-93', { annotation: STORY }, () => {
  let operator: string;

  // Fresh for each test: an access token lasts 5 minutes (riaride-realm.json).
  test.beforeEach(async () => {
    operator = await tokenFor(OPERATOR);
  });

  test("an assigned ticket appears in the technician's list", async ({ page, browser }) => {
    const code = await bikeAtNewHub(operator);
    await logIn(page, OPERATOR);
    await page.getByRole('link', { name: 'Maintenance tickets' }).click();
    await openTicketInUi(page, code);

    // The list pages by deadline, so the new ticket may be on a later page.
    const row = await pageListing(openTickets(page), code);
    await row.getByLabel(`Technician for ${code}`).selectOption({ label: TECHNICIAN_NAME });

    await expect(page.getByText(`${code} assigned to ${TECHNICIAN_NAME}.`)).toBeVisible();
    const context = await browser.newContext();
    const technicianPage = await context.newPage();
    await logIn(technicianPage, TECHNICIAN);
    const mine = technicianPage.getByRole('region', { name: 'My open tickets' });
    await expect(await pageListing(mine, code)).toBeVisible();
    // Closing asks for confirmation (RIA-1145); the context closes only once the platform answered.
    await technicianPage.getByRole('button', { name: `Close ticket for ${code}` }).click();
    await technicianPage.getByRole('button', { name: 'Confirm close' }).click();
    await expect(technicianPage.getByText(`Ticket for ${code} closed.`)).toBeVisible();
    await context.close();
  });

  test('a ticket opened elsewhere is listed for the operator to assign', async ({ page }) => {
    const code = await bikeAtNewHub(operator);
    await openTicket(operator, code);

    await logIn(page, OPERATOR);
    await page.getByRole('link', { name: 'Maintenance tickets' }).click();

    const row = await pageListing(openTickets(page), code);
    await expect(row.getByLabel(`Technician for ${code}`)).toBeVisible();
  });

  test('the operator sees the technicians that tickets can be given to', async ({ page }) => {
    const code = await bikeAtNewHub(operator);
    await logIn(page, OPERATOR);
    await page.getByRole('link', { name: 'Maintenance tickets' }).click();
    await openTicketInUi(page, code);

    await expect(
      page.getByText('The technicians cannot be listed right now, so tickets cannot be assigned.'),
    ).toHaveCount(0);
    const row = await pageListing(openTickets(page), code);
    await expect(
      row.getByLabel(`Technician for ${code}`).getByRole('option', { name: TECHNICIAN_NAME }),
    ).toHaveCount(1);
  });

  test('the maintenance workspace with an open ticket has no serious accessibility violation, in English and Portuguese', async ({
    page,
  }) => {
    const code = await bikeAtNewHub(operator);
    await logIn(page, OPERATOR);
    await page.getByRole('link', { name: 'Maintenance tickets' }).click();
    await openTicketInUi(page, code);
    await expectNoSeriousAccessibilityViolations(page);

    await switchLanguage(page, 'pt');
    await expect(
      page.getByRole('heading', { level: 1, name: 'Pedidos de manutenção' }),
    ).toBeVisible();
    await expectNoSeriousAccessibilityViolations(page);
  });
});
