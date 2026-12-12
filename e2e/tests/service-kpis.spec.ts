import { expect, test, type Page } from '@playwright/test';
import { ADMIN, MANAGER_PRAIA, OPERATOR } from '../support/env';
import { expectNoSeriousAccessibilityViolations, logIn, switchLanguage } from '../support/pages';

// RIA-122 and RIA-123: the hotel manager reads the service indicators in the backoffice.
// RIA-122 acceptance criterion (Jira): "Given last month's data, when the manager opens the KPIs,
// then they see the four indicators per hotel" (utilization, availability against the SLA, trips
// per day, time to repair). RIA-123: "the manager sees API latency, error rate and telemetry lag,
// up to date." Labels from frontend/src/locales/en/hotel.json (kpis). The "requirements"
// annotations link each result to its story in Xray.
const KPIS = { type: 'requirements', description: 'RIA-122' };
const METRICS = { type: 'requirements', description: 'RIA-123' };

const BUSINESS = ['Utilization', 'Availability against the SLA', 'Trips per day', 'time to repair'];
const TECHNICAL = ['API latency, p95', 'Error rate', 'Telemetry lag'];

function indicators(page: Page) {
  return page.getByRole('region', { name: 'Service indicators' });
}

// An indicator shows its label with a value: a number with its unit, never a blank. Labels match
// by substring, so "Average time to repair" also counts as "Time to repair".
async function expectIndicatorWithValue(page: Page, label: string): Promise<void> {
  const region = indicators(page);
  await expect(region.getByText(label).first()).toBeVisible();
  await expect(region).toContainText(new RegExp(`${escape(label)}[\\s\\S]*?\\d`, 'i'));
}

function escape(text: string): string {
  return text.replace(/[.*+?^${}()|[\]\\]/g, '\\$&');
}

test.describe('Service KPIs @RIA-122', { annotation: KPIS }, () => {
  test('the manager sees the four indicators', async ({ page }) => {
    await logIn(page, MANAGER_PRAIA);

    await expect(indicators(page)).toBeVisible();
    await expect(indicators(page).getByText('The indicators are not available yet')).toHaveCount(0);
    for (const label of BUSINESS) {
      await expectIndicatorWithValue(page, label);
    }
  });

  test('the indicators are given per hotel', async ({ page }) => {
    await logIn(page, ADMIN);
    await page.getByRole('link', { name: 'Hotel backoffice' }).click();

    for (const hotel of ['Marés Centro', 'Marés Praia', 'Marés Salinas']) {
      await expect(indicators(page)).toContainText(hotel);
    }
  });

  test('an operator cannot open the indicators', async ({ page }) => {
    await logIn(page, OPERATOR);

    await page.goto('/hotel');

    await expect(page.getByText('This area is not part of your role')).toBeVisible();
    await expect(indicators(page)).toHaveCount(0);
  });

  test('the indicators have no serious accessibility violation, in English and Portuguese', async ({
    page,
  }) => {
    await logIn(page, MANAGER_PRAIA);
    await expect(indicators(page)).toBeVisible();
    await expectNoSeriousAccessibilityViolations(page);

    await switchLanguage(page, 'pt');
    await expect(page.getByRole('region', { name: 'Indicadores do serviço' })).toBeVisible();
    await expectNoSeriousAccessibilityViolations(page);
  });
});

test.describe('Technical metrics @RIA-123', { annotation: METRICS }, () => {
  test('the manager sees API latency, error rate and telemetry lag with their values', async ({
    page,
  }) => {
    await logIn(page, MANAGER_PRAIA);

    for (const label of TECHNICAL) {
      await expectIndicatorWithValue(page, label);
    }
  });

  // The backend serves /actuator/prometheus without a token on its management port (RIA-175),
  // which only the Compose network reaches; the public port no longer serves it, and this pins
  // that the public site cannot reach it either. The frontend's nginx forwards the raw URI under /api/v1/, so the public
  // site must not reach it, by path or by a `;` trick: nginx answers 404 for any /actuator segment
  // and Spring's StrictHttpFirewall rejects `..;`. The 404 pins the nginx rule: without it,
  // /actuator/prometheus would get the single-page app with 200. Encoded dots are not tried: the
  // client normalises them.
  test('the Prometheus metrics are not served through the public site', async ({ request }) => {
    const paths = [
      '/actuator/prometheus',
      '/api/v1/actuator/prometheus',
      '/api/v1/..;/..;/actuator/prometheus',
    ];

    for (const path of paths) {
      const response = await request.get(path, { failOnStatusCode: false });
      const body = await response.text();
      expect(response.status(), path).toBe(404);
      expect(body, path).not.toContain('# HELP');
      expect(body, path).not.toContain('riaride_');
    }
  });
});
