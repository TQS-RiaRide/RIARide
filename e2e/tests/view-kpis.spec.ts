import { expect, test } from '@playwright/test';
import { SALINAS_MANAGER } from '../support/env';
import { expectNoSeriousAccessibilityViolations, logIn } from '../support/pages';

// RIA-122: a hotel manager opens last month's service KPIs in the web UI (core use case, QA Manual
// 5.3). The values on the stack's data are not asserted here: KpiApiIT and Cucumber cover the
// calculations; this covers the UI path and that a manager sees their own hotel only.
// The "requirements" annotation becomes a JUnit property, so Xray links each result to the story.
const STORY = { type: 'requirements', description: 'RIA-122' };

test.describe('View the service KPIs @RIA-122', { annotation: STORY }, () => {
  test("the manager sees last month's four indicators for their hotel only", async ({ page }) => {
    await logIn(page, SALINAS_MANAGER);

    await page.getByRole('link', { name: 'Hotel backoffice' }).click();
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

  test('the KPI page has no serious accessibility violation, in English and Portuguese', async ({
    page,
  }) => {
    await logIn(page, SALINAS_MANAGER);
    await page.getByRole('link', { name: 'Hotel backoffice' }).click();
    await expect(page.getByRole('region', { name: 'Service indicators' })).toBeVisible();

    await expectNoSeriousAccessibilityViolations(page);

    await page.getByLabel('Language').selectOption('pt');
    await expect(page.getByRole('region', { name: 'Indicadores do serviço' })).toBeVisible();
    await expectNoSeriousAccessibilityViolations(page);
  });
});
