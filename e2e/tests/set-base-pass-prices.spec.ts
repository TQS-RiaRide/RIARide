import { expect, test } from '@playwright/test';
import { passPrices, setPassPrice, tokenFor, type PassPrice } from '../support/api';
import { APP_URL, HOTEL_MANAGER, MANAGER_PRAIA, MANAGER_SALINAS, OPERATOR } from '../support/env';
import { HOTELS, buyPass, currentPass, guestToken, guestWithStay } from '../support/guests';
import { expectNoSeriousAccessibilityViolations, logIn } from '../support/pages';

// RIA-121: a hotel manager changes the base price of a pass in the backoffice, for the three
// hotels (BR3). Acceptance criteria (Jira): a new price for the 1-day pass is used by new purchases
// at the three hotels; a pass already bought keeps its original price. The prices are shared by the whole stack,
// so the ones found before each test are put back after it, through the API. The "requirements"
// annotation becomes a JUnit property, so Xray links each result to the story.
const STORY = { type: 'requirements', description: 'RIA-121' };

test.describe('Set the base pass prices @RIA-121', { annotation: STORY }, () => {
  let before: PassPrice[];

  test.beforeEach(async () => {
    before = await passPrices();
  });

  test.afterEach(async () => {
    const manager = await tokenFor(HOTEL_MANAGER);
    for (const price of before) {
      await setPassPrice(manager, price.passType, price.priceCents);
    }
  });

  test('the manager changes the price of the 1-day pass and the landing page shows it', async ({
    page,
    browser,
  }) => {
    await logIn(page, HOTEL_MANAGER);
    await page.getByRole('link', { name: 'Hotel backoffice' }).click();
    await page
      .getByRole('navigation', { name: 'Sections' })
      .getByRole('link', { name: 'Settings' })
      .click();

    const prices = page.getByRole('region', { name: 'Base prices of the passes' });
    await prices.getByLabel('Price of the 1-day pass (€)').fill('9.50');
    await prices.getByRole('button', { name: 'Save the price of the 1-day pass' }).click();

    await expect(prices.getByRole('status')).toHaveText(
      'The 1-day pass now costs €9.50 at the three hotels. Passes already bought keep their price.',
    );
    await expect(prices.getByLabel('Price of the 1-day pass (€)')).toHaveValue('9.50');
    expect((await passPrices()).find((p) => p.passType === 'ONE_DAY')?.priceCents).toBe(950);

    // A visitor who is not logged in, as the manager's session would open their workspace.
    const visitor = await browser.newPage({ baseURL: APP_URL });
    await visitor.goto('/');
    await expect(visitor.getByText('Passes from €9.50')).toBeVisible();
    await visitor.close();
  });

  test('a new 1-day price is used by new purchases at the three hotels @BR3', async ({ page }) => {
    await logIn(page, HOTEL_MANAGER);
    await page.getByRole('link', { name: 'Hotel backoffice' }).click();
    await page
      .getByRole('navigation', { name: 'Sections' })
      .getByRole('link', { name: 'Settings' })
      .click();

    const prices = page.getByRole('region', { name: 'Base prices of the passes' });
    await prices.getByLabel('Price of the 1-day pass (€)').fill('9.50');
    await prices.getByRole('button', { name: 'Save the price of the 1-day pass' }).click();
    await expect(prices.getByRole('status')).toContainText('now costs €9.50');

    for (const [hotel, manager] of [
      [HOTELS.praia, MANAGER_PRAIA],
      [HOTELS.salinas, MANAGER_SALINAS],
      [HOTELS.centro, HOTEL_MANAGER],
    ] as const) {
      const guest = await guestWithStay(await tokenFor(manager), hotel.id);
      const pass = await buyPass(await guestToken(guest), 'ONE_DAY');
      expect(pass.priceCents).toBe(950);
    }
  });

  test('a pass already bought keeps its original price', async ({ page }) => {
    const guest = await guestWithStay(await tokenFor(HOTEL_MANAGER), HOTELS.centro.id);
    const bought = await buyPass(await guestToken(guest), 'ONE_DAY');
    await logIn(page, HOTEL_MANAGER);
    await page.getByRole('link', { name: 'Hotel backoffice' }).click();
    await page
      .getByRole('navigation', { name: 'Sections' })
      .getByRole('link', { name: 'Settings' })
      .click();

    const prices = page.getByRole('region', { name: 'Base prices of the passes' });
    const changed = bought.priceCents === 950 ? '9.75' : '9.50';
    await prices.getByLabel('Price of the 1-day pass (€)').fill(changed);
    await prices.getByRole('button', { name: 'Save the price of the 1-day pass' }).click();
    await expect(prices.getByRole('status')).toContainText(`now costs €${changed}`);

    expect((await currentPass(await guestToken(guest)))?.priceCents).toBe(bought.priceCents);
  });

  for (const price of ['0', '-5']) {
    test(`a price of ${price} is refused`, async ({ page }) => {
      await logIn(page, HOTEL_MANAGER);
      await page.getByRole('link', { name: 'Hotel backoffice' }).click();
      await page
        .getByRole('navigation', { name: 'Sections' })
        .getByRole('link', { name: 'Settings' })
        .click();

      const prices = page.getByRole('region', { name: 'Base prices of the passes' });
      await prices.getByLabel('Price of the 1-day pass (€)').fill(price);
      await prices.getByRole('button', { name: 'Save the price of the 1-day pass' }).click();

      await expect(prices.getByRole('alert')).toHaveText('Enter a price from €0.01 to €500.00.');
      expect(await passPrices()).toEqual(before);
    });
  }

  test('a price above 500 euros is refused and the price stays', async ({ page }) => {
    await logIn(page, HOTEL_MANAGER);
    await page.getByRole('link', { name: 'Hotel backoffice' }).click();
    await page
      .getByRole('navigation', { name: 'Sections' })
      .getByRole('link', { name: 'Settings' })
      .click();

    const prices = page.getByRole('region', { name: 'Base prices of the passes' });
    await prices.getByLabel('Price of the 1-day pass (€)').fill('1000.00');
    await prices.getByRole('button', { name: 'Save the price of the 1-day pass' }).click();

    await expect(prices.getByRole('alert')).toHaveText('Enter a price from €0.01 to €500.00.');
    await expect(prices.getByLabel('Price of the 1-day pass (€)')).toHaveAttribute(
      'aria-invalid',
      'true',
    );
    expect(await passPrices()).toEqual(before);
  });

  test('the base prices have no serious accessibility violation, in English and Portuguese', async ({
    page,
  }) => {
    await logIn(page, HOTEL_MANAGER);
    await page.getByRole('link', { name: 'Hotel backoffice' }).click();
    await page
      .getByRole('navigation', { name: 'Sections' })
      .getByRole('link', { name: 'Settings' })
      .click();
    await expect(page.getByRole('heading', { name: 'Base prices of the passes' })).toBeVisible();

    await expectNoSeriousAccessibilityViolations(page);

    await page.getByLabel('Language').selectOption('pt');
    await expect(page.getByRole('heading', { name: 'Preço base dos passes' })).toBeVisible();
    await expectNoSeriousAccessibilityViolations(page);
  });
});

test.describe('Set the base pass prices, other roles @RIA-121', { annotation: STORY }, () => {
  test('an operator cannot change the prices', async ({ page }) => {
    await logIn(page, OPERATOR);

    await page.goto('/hotel');

    await expect(page.getByText('This area is not part of your role')).toBeVisible();
  });
});
