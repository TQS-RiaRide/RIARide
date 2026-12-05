import { expect, test } from '@playwright/test';
import { routeFromMaresPraia, tokenFor, type Route } from '../support/api';
import { GUEST, MANAGER_PRAIA, OPERATOR } from '../support/env';
import { expectNoSeriousAccessibilityViolations, logIn, testData } from '../support/pages';

// RIA-116: a guest opens a suggested route in the web UI and sees its hubs in order and the bikes
// they can book at the first hub (core use case, QA Manual 5.3), with axe in both languages (T8).
// The route is published through the API by a Marés Praia manager (RIA-115). The rules behind it
// are covered by Cucumber; this covers the UI path. The "requirements" annotation becomes a JUnit
// property, so Xray links each result to the story.
const STORY = { type: 'requirements', description: 'RIA-116' };

test.describe('View a suggested route @RIA-116', { annotation: STORY }, () => {
  let route: Route;

  test.beforeAll(async () => {
    const { hubId } = testData();
    const run = `${Date.now().toString(36).toUpperCase()}-${test.info().workerIndex}`;
    route = await routeFromMaresPraia(
      await tokenFor(OPERATOR),
      await tokenFor(MANAGER_PRAIA),
      run,
      hubId,
    );
  });

  test('the guest opens a route and sees its hubs in order and the bikes at the start', async ({
    page,
  }) => {
    await logIn(page, GUEST);
    await page.getByRole('link', { name: 'Routes' }).click();
    await page.getByRole('link', { name: new RegExp(route.name) }).click();

    await expect(page.getByRole('heading', { level: 1 })).toHaveText(route.name);
    const stops = page.getByRole('list', { name: 'Hubs of the route, in order' });
    await expect(stops.getByRole('listitem')).toContainText(route.stops.map((s) => s.name));
    const start = route.stops[0].name;
    await expect(
      page.getByText(
        route.bookableBikesAtStart === 0
          ? `No bikes to book at ${start} right now`
          : new RegExp(`^${route.bookableBikesAtStart} bikes? to book at ${start} now$`),
      ),
    ).toBeVisible();
  });

  test('the routes have no serious accessibility violation, in English and Portuguese', async ({
    page,
  }) => {
    await logIn(page, GUEST);
    await page.getByRole('link', { name: 'Routes' }).click();
    await expect(page.getByRole('heading', { level: 1, name: 'Suggested routes' })).toBeVisible();
    await expect(page.getByRole('link', { name: new RegExp(route.name) })).toBeVisible();
    await expectNoSeriousAccessibilityViolations(page);

    await page.getByRole('link', { name: new RegExp(route.name) }).click();
    await expect(page.getByRole('heading', { level: 1 })).toHaveText(route.name);
    await expectNoSeriousAccessibilityViolations(page);

    await page.getByLabel('Language').selectOption('pt');
    await expect(page.getByRole('link', { name: 'Todas as rotas' })).toBeVisible();
    await expectNoSeriousAccessibilityViolations(page);
  });
});
