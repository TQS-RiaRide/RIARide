import { expect, test } from '@playwright/test';
import {
  batteryTicketAssignedTo,
  bikeBattery,
  bikeStatus,
  closeTicket,
  subjectOf,
  tokenFor,
} from '../support/api';
import { OPERATOR, TECHNICIAN } from '../support/env';
import {
  expectNoSeriousAccessibilityViolations,
  logIn,
  pageListing,
  testData,
} from '../support/pages';

// RIA-3822: the technician records a battery swap from an assigned battery maintenance ticket,
// setting the bike's battery to 100 % and returning the bike to available.
const STORY = { type: 'requirements', description: 'RIA-3822' };

test.describe('Record a battery swap @RIA-3822', { annotation: STORY }, () => {
  test('the technician records a battery swap and the bike returns to available at 100 %', async ({
    page,
  }) => {
    const { toSwap: toRepair, hubId } = testData();
    const operator = await tokenFor(OPERATOR);
    const technician = await tokenFor(TECHNICIAN);
    await batteryTicketAssignedTo(operator, toRepair, subjectOf(technician));
    expect(await bikeStatus(operator, hubId, toRepair)).toBe('MAINTENANCE');

    await logIn(page, TECHNICIAN);
    await page.getByRole('link', { name: 'Maintenance tickets' }).click();
    const mine = page.getByRole('region', { name: 'My open tickets' });
    await expect(await pageListing(mine, toRepair)).toBeVisible();
    await mine.getByRole('button', { name: `Record battery swap for ${toRepair}` }).click();
    const dialog = page.getByRole('dialog', { name: `Record battery swap for ${toRepair}?` });
    await expectNoSeriousAccessibilityViolations(page);
    await dialog.getByLabel('Resolution note (optional)').fill('Installed fresh pack.');
    await dialog.getByRole('button', { name: 'Confirm swap' }).click();

    await expect(page.getByRole('status').filter({ hasText: '100 %' })).toHaveText(
      `Battery swapped for ${toRepair} (100 %). Ticket closed. The bike is available again.`,
    );
    await expect(mine.getByRole('list').getByText(toRepair)).toHaveCount(0);
    expect(await bikeStatus(operator, hubId, toRepair)).toBe('AVAILABLE');
    expect(await bikeBattery(operator, hubId, toRepair)).toBe(100);

    await page.getByRole('button', { name: 'Show closed tickets' }).click();
    const history = page.getByRole('region', { name: 'Closed tickets' });
    const closedRow = history.getByRole('listitem').filter({ hasText: toRepair });
    await expect(closedRow).toContainText('Battery swapped (100 %)');
    await expect(closedRow).toContainText('Installed fresh pack.');
    await expectNoSeriousAccessibilityViolations(page);
  });

  test('the battery swap action has no serious accessibility violation in English and Portuguese', async ({
    page,
  }) => {
    const { toSwapList: toList } = testData();
    const operator = await tokenFor(OPERATOR);
    const technician = await tokenFor(TECHNICIAN);
    const ticketId = await batteryTicketAssignedTo(operator, toList, subjectOf(technician));
    try {
      await logIn(page, TECHNICIAN);
      await page.getByRole('link', { name: 'Maintenance tickets' }).click();
      await pageListing(page.getByRole('region', { name: 'My open tickets' }), toList);
      await expect(
        page.getByRole('button', { name: `Record battery swap for ${toList}` }),
      ).toBeVisible();
      await expectNoSeriousAccessibilityViolations(page);

      await page.getByLabel('Language').selectOption('pt');
      const ptButton = page.getByRole('button', {
        name: `Registar troca de bateria de ${toList}`,
      });
      await expect(ptButton).toBeVisible();
      await expect(ptButton).toHaveText('Registar troca');
      await expectNoSeriousAccessibilityViolations(page);
    } finally {
      await closeTicket(technician, ticketId);
    }
  });
});
