import { expect, test, type Page } from '@playwright/test';
import { tokenFor } from '../support/api';
import { MANAGER_PRAIA, OPERATOR } from '../support/env';
import { HOTELS, guestWithStay, newHub, unique, type Hub } from '../support/guests';
import { expectNoSeriousAccessibilityViolations, logIn, switchLanguage } from '../support/pages';

// RIA-115: a hotel manager publishes a suggested route in the backoffice: a name and the hubs in
// order, starting and ending at their hotel. Mirrors RIA-115-create-suggested-route.feature; the
// form fixes the start and the return at the chosen hotel, so the scenarios that the API refuses
// (a route not back at the hotel) become the form's own checks. The "requirements" annotation
// links each result to the story in Xray.
const STORY = { type: 'requirements', description: 'RIA-115' };

function routeForm(page: Page) {
  return page.getByRole('region', { name: 'Suggested routes' });
}

async function fillRoute(page: Page, name: string, hotel: string, stops: Hub[]): Promise<void> {
  const form = routeForm(page);
  await form.getByLabel('Route name').fill(name);
  await form.getByLabel('Starts and ends at').selectOption({ label: hotel });
  for (const [index, stop] of stops.entries()) {
    if (index > 0) await form.getByRole('button', { name: 'Add a stop' }).click();
    await form.getByLabel(`Stop ${index + 1}`, { exact: true }).selectOption({ label: stop.name });
  }
}

async function publish(page: Page): Promise<void> {
  await routeForm(page).getByRole('button', { name: 'Publish route' }).click();
}

test.describe('Create a suggested route @RIA-115', { annotation: STORY }, () => {
  let praiaHub: Hub;
  let salinasHub: Hub;
  let spotA: Hub;
  let spotB: Hub;

  // The E2E stack seeds the hotels but no hub at them, and the form only offers HOTEL hubs as the
  // start, so the run registers its own hotel hubs.
  test.beforeAll(async () => {
    const operator = await tokenFor(OPERATOR);
    praiaHub = await newHub(operator, unique('E2E Marés Praia'), 6, undefined, HOTELS.praia.name);
    salinasHub = await newHub(
      operator,
      unique('E2E Marés Salinas'),
      6,
      undefined,
      HOTELS.salinas.name,
    );
    spotA = await newHub(operator, unique('E2E Centro Histórico'), 6);
    spotB = await newHub(operator, unique('E2E Salinas'), 6);
  });

  test('a route that starts and ends at the hotel is published and guests can open it', async ({
    page,
    browser,
  }) => {
    const name = unique('Ria em família');
    await logIn(page, MANAGER_PRAIA);
    await page
      .getByRole('navigation', { name: 'Sections' })
      .getByRole('link', { name: 'Routes' })
      .click();

    await fillRoute(page, name, praiaHub.name, [spotA, spotB]);
    await publish(page);

    await expect(
      page.getByText(`Route “${name}” published. Guests can open it now.`),
    ).toBeVisible();
    await expect(routeForm(page).getByRole('list', { name: 'Published routes' })).toContainText(
      name,
    );
    const guest = await guestWithStay(await tokenFor(MANAGER_PRAIA), HOTELS.praia.id);
    const context = await browser.newContext();
    const guestPage = await context.newPage();
    await logIn(guestPage, guest.email, guest.password);
    await guestPage.getByRole('link', { name: 'Routes' }).click();
    await guestPage.getByRole('link', { name: new RegExp(name) }).click();
    await expect(
      guestPage.getByRole('list', { name: 'Hubs of the route, in order' }).getByRole('listitem'),
    ).toContainText([praiaHub.name, spotA.name, spotB.name, praiaHub.name]);
    await context.close();
  });

  test('a route needs a name', async ({ page }) => {
    await logIn(page, MANAGER_PRAIA);
    await page
      .getByRole('navigation', { name: 'Sections' })
      .getByRole('link', { name: 'Routes' })
      .click();

    await fillRoute(page, '', praiaHub.name, [spotA]);
    await publish(page);

    await expect(
      routeForm(page).getByText('Give the route a name of up to 80 characters.'),
    ).toBeVisible();
    await expect(routeForm(page).getByLabel('Route name')).toHaveAttribute('aria-invalid', 'true');
  });

  test('the route name takes up to 80 characters', async ({ page }) => {
    await logIn(page, MANAGER_PRAIA);
    await page
      .getByRole('navigation', { name: 'Sections' })
      .getByRole('link', { name: 'Routes' })
      .click();

    await routeForm(page).getByLabel('Route name').fill('R'.repeat(81));

    await expect(routeForm(page).getByLabel('Route name')).toHaveValue('R'.repeat(80));
  });

  test('a route needs the hotel it starts and ends at', async ({ page }) => {
    await logIn(page, MANAGER_PRAIA);
    await page
      .getByRole('navigation', { name: 'Sections' })
      .getByRole('link', { name: 'Routes' })
      .click();
    const form = routeForm(page);

    await form.getByLabel('Route name').fill(unique('No hotel'));
    await form.getByLabel('Stop 1', { exact: true }).selectOption({ label: spotA.name });
    await publish(page);

    await expect(form.getByText('Choose the hotel the route starts and ends at.')).toBeVisible();
    await expect(form.getByLabel('Starts and ends at')).toHaveAttribute('aria-invalid', 'true');
  });

  test('a route needs at least one stop between the start and the return', async ({ page }) => {
    await logIn(page, MANAGER_PRAIA);
    await page
      .getByRole('navigation', { name: 'Sections' })
      .getByRole('link', { name: 'Routes' })
      .click();
    const form = routeForm(page);

    await form.getByLabel('Route name').fill(unique('No stops'));
    await form.getByLabel('Starts and ends at').selectOption({ label: praiaHub.name });
    await publish(page);

    await expect(
      form.getByText('Add at least one stop between the start and the return.'),
    ).toBeVisible();
  });

  test('two stops in a row cannot be the same hub', async ({ page }) => {
    await logIn(page, MANAGER_PRAIA);
    await page
      .getByRole('navigation', { name: 'Sections' })
      .getByRole('link', { name: 'Routes' })
      .click();

    await fillRoute(page, unique('Repeated'), praiaHub.name, [spotA, spotA]);
    await publish(page);

    await expect(
      routeForm(page).getByText('Two stops in a row cannot be the same hub.'),
    ).toBeVisible();
  });

  // The API refuses a route from another hotel (CucumberIT); the form does not offer one
  // (RIA-1132).
  test('a manager is not offered another hotel as the start', async ({ page }) => {
    await logIn(page, MANAGER_PRAIA);
    await page
      .getByRole('navigation', { name: 'Sections' })
      .getByRole('link', { name: 'Routes' })
      .click();
    const start = routeForm(page).getByLabel('Starts and ends at');

    await expect(start.getByRole('option', { name: praiaHub.name })).toBeAttached();
    await expect(start.getByRole('option', { name: salinasHub.name })).toHaveCount(0);
  });

  test('a stop can be removed before publishing', async ({ page }) => {
    await logIn(page, MANAGER_PRAIA);
    await page
      .getByRole('navigation', { name: 'Sections' })
      .getByRole('link', { name: 'Routes' })
      .click();
    await fillRoute(page, unique('Removed stop'), praiaHub.name, [spotA, spotB]);

    await routeForm(page).getByRole('button', { name: 'Remove stop 2' }).click();

    await expect(routeForm(page).getByLabel('Stop 2', { exact: true })).toHaveCount(0);
    await publish(page);
    await expect(page.getByText(/published\. Guests can open it now\.$/)).toBeVisible();
  });

  test('the route form has no serious accessibility violation, in English and Portuguese', async ({
    page,
  }) => {
    await logIn(page, MANAGER_PRAIA);
    await page
      .getByRole('navigation', { name: 'Sections' })
      .getByRole('link', { name: 'Routes' })
      .click();
    await fillRoute(page, '', praiaHub.name, [spotA]);
    await publish(page);
    await expectNoSeriousAccessibilityViolations(page);

    await switchLanguage(page, 'pt');
    await expect(page.getByRole('heading', { level: 2, name: 'Rotas sugeridas' })).toBeVisible();
    await expectNoSeriousAccessibilityViolations(page);
  });
});
