import { expect, test } from '@playwright/test';
import { MANAGER_SALINAS } from '../support/env';
import { expectNoSeriousAccessibilityViolations, logIn, switchLanguage } from '../support/pages';

// RIA-122: a hotel manager opens last month's service KPIs in the web UI (core use case, QA Manual
// 5.3). The values on the stack's data are not asserted here: KpiApiIT and Cucumber cover the
// calculations; this covers the UI path and that a manager sees their own hotel only.
// The "requirements" annotation becomes a JUnit property, so Xray links each result to the story.
const STORY = { type: 'requirements', description: 'RIA-122' };

test.describe('View the service KPIs @RIA-122', { annotation: STORY }, () => {
  test("the manager sees last month's four indicators for their hotel only", async ({ page }) => {
    await logIn(page, MANAGER_SALINAS);

    await page.getByRole('link', { name: 'Hotel backoffice' }).click();
    await page
      .getByRole('navigation', { name: 'Sections' })
      .getByRole('link', { name: 'Indicators' })
      .click();
    const panel = page.getByRole('region', { name: 'Service indicators' });
    const table = panel.getByRole('table');
    await expect(table).toBeVisible();

    for (const header of [
      'Utilization',
      /Availability against the SLA/,
      'Trips per day',
      'Average time to repair',
    ]) {
      await expect(table.getByRole('columnheader', { name: header })).toBeVisible();
    }
    const rows = table.locator('tbody tr');
    await expect(rows).toHaveCount(1);
    await expect(rows.first().getByRole('rowheader')).toHaveText('Marés Salinas');
  });

  // QA Manual 5.4 (T8): the backoffice page holds the service indicators, the technical metrics, the
  // rules of use and the hub capacity, so one check covers the panels a manager reads.
  test('the hotel backoffice has no serious accessibility violation, in both languages', async ({
    page,
  }) => {
    await logIn(page, MANAGER_SALINAS);
    await page.getByRole('link', { name: 'Hotel backoffice' }).click();
    await page
      .getByRole('navigation', { name: 'Sections' })
      .getByRole('link', { name: 'Indicators' })
      .click();
    await expect(
      page.getByRole('region', { name: 'Service indicators' }).getByRole('table'),
    ).toBeVisible();

    await expectNoSeriousAccessibilityViolations(page);

    await switchLanguage(page, 'pt');
    await expect(page.getByRole('region', { name: 'Indicadores do serviço' })).toBeVisible();
    await expectNoSeriousAccessibilityViolations(page);
  });
});
