import { expect, test } from '@playwright/test';
import { bikeStatus, closeTicket, subjectOf, ticketAssignedTo, tokenFor } from '../support/api';
import { OPERATOR, TECHNICIAN } from '../support/env';
import {
  expectNoSeriousAccessibilityViolations,
  logIn,
  pageListing,
  testData,
} from '../support/pages';

// RIA-94: the technician closes their maintenance ticket after the repair, from the web UI, and
// the bike is available again (core use case, QA Manual 5.3). The rules behind it are covered by
// Cucumber; this covers the UI path. The operator opens and assigns the ticket through the API
// (RIA-92 and RIA-93 have their own UI tests). The "requirements" annotation becomes a JUnit
// property, so Xray links each result to the story.
const STORY = { type: 'requirements', description: 'RIA-94' };

test.describe('Close a maintenance ticket @RIA-94', { annotation: STORY }, () => {
  test('the technician closes their ticket and the bike is available again', async ({ page }) => {
    const { toRepair, hubId } = testData();
    const operator = await tokenFor(OPERATOR);
    const technician = await tokenFor(TECHNICIAN);
    await ticketAssignedTo(operator, toRepair, subjectOf(technician));
    expect(await bikeStatus(operator, hubId, toRepair)).toBe('MAINTENANCE');

    await logIn(page, TECHNICIAN);
    await page.getByRole('link', { name: 'Maintenance tickets' }).click();
    const mine = page.getByRole('region', { name: 'My open tickets' });
    // RIA-1145: the technician reads where the bike is, then confirms with a note.
    const row = await pageListing(mine, toRepair);
    await expect(row).toBeVisible();
    await expect(row).toContainText('Hub: E2E hub');
    await mine.getByRole('button', { name: `Close ticket for ${toRepair}` }).click();
    const dialog = page.getByRole('dialog', { name: `Close ticket for ${toRepair}?` });
    await expectNoSeriousAccessibilityViolations(page);
    await dialog.getByLabel('Resolution note (optional)').fill('Replaced the chain.');
    await dialog.getByRole('button', { name: 'Confirm close' }).click();

    await expect(page.getByRole('status').filter({ hasText: 'closed' })).toHaveText(
      `Ticket for ${toRepair} closed. The bike is available again.`,
    );
    // The status line names the bike too, so only the list itself is searched.
    await expect(mine.getByRole('list').getByText(toRepair)).toHaveCount(0);
    expect(await bikeStatus(operator, hubId, toRepair)).toBe('AVAILABLE');

    // The last ticket closed is the first one listed (RIA-1145).
    await page.getByRole('button', { name: 'Show closed tickets' }).click();
    const history = page.getByRole('region', { name: 'Closed tickets' });
    const closedRow = history
      .getByRole('listitem')
      .filter({ hasText: toRepair })
      .filter({ hasText: 'Replaced the chain.' })
      .first();
    await expect(closedRow).toContainText('Closed ');
    await expect(closedRow).toContainText('Replaced the chain.');
    await expectNoSeriousAccessibilityViolations(page);
  });

  test('the technician’s tickets have no serious accessibility violation, in English and Portuguese', async ({
    page,
  }) => {
    const { toList } = testData();
    const operator = await tokenFor(OPERATOR);
    const technician = await tokenFor(TECHNICIAN);
    const ticketId = await ticketAssignedTo(operator, toList, subjectOf(technician));
    try {
      await logIn(page, TECHNICIAN);
      await page.getByRole('link', { name: 'Maintenance tickets' }).click();
      await pageListing(page.getByRole('region', { name: 'My open tickets' }), toList);
      await expect(page.getByRole('button', { name: `Close ticket for ${toList}` })).toBeVisible();

      await expectNoSeriousAccessibilityViolations(page);

      await page.getByLabel('Language').selectOption('pt');
      await expect(page.getByRole('button', { name: `Fechar pedido de ${toList}` })).toBeVisible();
      await expectNoSeriousAccessibilityViolations(page);
    } finally {
      // The list pages by deadline, so no run leaves an open ticket in the technician's list.
      await closeTicket(technician, ticketId);
    }
  });
});
