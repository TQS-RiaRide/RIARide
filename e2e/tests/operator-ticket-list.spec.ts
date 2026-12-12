import { expect, test } from '@playwright/test';
import { closeTicket, subjectOf, ticketAssignedTo, tokenFor } from '../support/api';
import { OPERATOR, TECHNICIAN } from '../support/env';
import {
  expectNoSeriousAccessibilityViolations,
  logIn,
  pageListing,
  testData,
} from '../support/pages';

// RIA-95: the operator's list of open tickets comes from the platform (GET /api/v1/tickets), so it
// shows a ticket opened in another browser, which the list kept in the browser never could. The
// out-of-SLA mark needs the deadline to pass, 24 hours, so it is covered by Cucumber, the
// integration tests and the component tests; here the new ticket has no mark. The ticket is opened
// and assigned through the API and closed at the end, so no run leaves it open. The
// "requirements" annotation becomes a JUnit property, so Xray links each result to the story.
const STORY = { type: 'requirements', description: 'RIA-95' };

test.describe('Operator ticket list @RIA-95', { annotation: STORY }, () => {
  test('the operator sees a ticket opened elsewhere, not marked out of SLA', async ({ page }) => {
    const { elsewhere } = testData();
    const operator = await tokenFor(OPERATOR);
    const technician = await tokenFor(TECHNICIAN);
    const ticketId = await ticketAssignedTo(operator, elsewhere, subjectOf(technician));
    try {
      await logIn(page, OPERATOR);
      await page.getByRole('link', { name: 'Maintenance tickets' }).click();
      const list = page.getByRole('region', { name: 'Open tickets' });

      const row = await pageListing(list, elsewhere);

      await expect(row).toContainText('Chain keeps slipping');
      await expect(row.getByText('Out of SLA')).toHaveCount(0);
      await expectNoSeriousAccessibilityViolations(page);
    } finally {
      await closeTicket(technician, ticketId);
    }
  });
});
