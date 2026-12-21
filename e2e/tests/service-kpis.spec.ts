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
const MONTH = { type: 'requirements', description: 'RIA-1151' };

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
    await page
      .getByRole('navigation', { name: 'Sections' })
      .getByRole('link', { name: 'Indicators' })
      .click();

    await expect(indicators(page)).toBeVisible();
    await expect(indicators(page).getByText('The indicators are not available yet')).toHaveCount(0);
    for (const label of BUSINESS) {
      await expectIndicatorWithValue(page, label);
    }
  });

  test('the indicators are given per hotel', async ({ page }) => {
    await logIn(page, ADMIN);
    await page.getByRole('link', { name: 'Hotel backoffice' }).click();
    await page
      .getByRole('navigation', { name: 'Sections' })
      .getByRole('link', { name: 'Indicators' })
      .click();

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
    await page
      .getByRole('navigation', { name: 'Sections' })
      .getByRole('link', { name: 'Indicators' })
      .click();
    await expect(indicators(page)).toBeVisible();
    await expectNoSeriousAccessibilityViolations(page);

    await switchLanguage(page, 'pt');
    await expect(page.getByRole('region', { name: 'Indicadores do serviço' })).toBeVisible();
    await expectNoSeriousAccessibilityViolations(page);
  });
});

// The month as Vila Ria counts it, so many months back: "2026-11".
function monthInVilaRia(monthsBack: number): string {
  const [year, month] = new Intl.DateTimeFormat('en-CA', {
    year: 'numeric',
    month: '2-digit',
    timeZone: 'Europe/Lisbon',
  })
    .format(new Date())
    .split('-')
    .map(Number);
  return new Date(Date.UTC(year, month - 1 - monthsBack, 1)).toISOString().slice(0, 7);
}

test.describe('Choosing the month @RIA-1151', { annotation: MONTH }, () => {
  test('the manager chooses the month with the keyboard', async ({ page }) => {
    // Chromium on macOS shows a select as a native menu, which ignores the keys Playwright sends;
    // CI and the containers run on Linux, where the arrow key changes the value.
    test.skip(process.platform === 'darwin', 'a native select ignores keyboard events on macOS');
    await logIn(page, MANAGER_PRAIA);
    await page
      .getByRole('navigation', { name: 'Sections' })
      .getByRole('link', { name: 'Indicators' })
      .click();
    const select = indicators(page).getByRole('combobox', { name: 'Month' });
    await expect(select).toHaveValue(monthInVilaRia(1));
    await expect(select.getByRole('option')).toHaveCount(13);

    await select.focus();
    await page.keyboard.press('ArrowUp');

    await expect(select).toHaveValue(monthInVilaRia(0));
    await expect(select).toBeFocused();
    await expect(indicators(page).getByRole('table', { name: /so far/ })).toBeVisible();
  });

  test('a month without data says so', async ({ page }) => {
    await logIn(page, MANAGER_PRAIA);
    await page
      .getByRole('navigation', { name: 'Sections' })
      .getByRole('link', { name: 'Indicators' })
      .click();

    // A year back is before the platform had any bike or trip.
    await indicators(page)
      .getByRole('combobox', { name: 'Month' })
      .selectOption(monthInVilaRia(12));

    await expect(indicators(page).getByText('There is no data for this month')).toBeVisible();
    await expectNoSeriousAccessibilityViolations(page);
  });
});

test.describe('Technical metrics @RIA-123', { annotation: METRICS }, () => {
  test('the manager sees API latency, error rate and telemetry lag with their values', async ({
    page,
  }) => {
    await logIn(page, MANAGER_PRAIA);
    await page
      .getByRole('navigation', { name: 'Sections' })
      .getByRole('link', { name: 'Indicators' })
      .click();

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
