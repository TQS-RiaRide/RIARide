import { expect, test, type Page, type TestInfo } from '@playwright/test';
import { existsSync, mkdirSync, readFileSync, writeFileSync } from 'node:fs';
import path from 'node:path';
import { setPassPrice, tokenFor } from '../support/api';
import { MANAGER_CENTRO, MANAGER_PRAIA, MANAGER_SALINAS, OPERATOR } from '../support/env';
import { HOTELS, buyPass, currentPass, guestToken, guestWithStay } from '../support/guests';
import { expectNoSeriousAccessibilityViolations, logIn, switchLanguage } from '../support/pages';

// RIA-121: the hotel manager sets the base price of each pass type in the backoffice, one price
// for the three hotels (BR3). Acceptance criteria (Jira): a new price for the 1-day pass is used
// by new purchases at the three hotels; a pass already bought keeps its original price. Labels
// from the story's locale (hotel.json "prices"). The price is a group-wide setting, so each test
// puts the original price back, and these tests run alone, after the others
// (playwright.config.ts). The "requirements" annotation links each result to the story in Xray.
const STORY = { type: 'requirements', description: 'RIA-121' };

const ONE_DAY = '1-day pass';

function prices(page: Page) {
  return page.getByRole('region', { name: 'Base prices of the passes' });
}

// The original price is kept in a file of the run's output folder, not in the worker: after a
// failed test Playwright starts a new worker, which runs beforeAll again, and if the restore had
// failed too it would read the changed price as the original. The folder is emptied at the start
// of each run, so a run reads the price once.
function savedOriginalPrice(testInfo: TestInfo): string {
  return path.join(testInfo.project.outputDir, 'original-one-day-price.txt');
}

async function setPrice(page: Page, pass: string, euros: string): Promise<void> {
  await prices(page).getByLabel(`Price of the ${pass} (€)`).fill(euros);
  await prices(page)
    .getByRole('button', { name: `Save the price of the ${pass}` })
    .click();
}

test.describe('Set the base pass prices @RIA-121', { annotation: STORY }, () => {
  let original = '';

  test.beforeAll(async ({ browser }, testInfo) => {
    const saved = savedOriginalPrice(testInfo);
    if (existsSync(saved)) {
      original = readFileSync(saved, 'utf8');
      return;
    }
    const page = await browser.newPage();
    await logIn(page, MANAGER_PRAIA);
    original = await prices(page).getByLabel(`Price of the ${ONE_DAY} (€)`).inputValue();
    await page.close();
    mkdirSync(path.dirname(saved), { recursive: true });
    writeFileSync(saved, original);
  });

  test.beforeEach(async ({ page }) => {
    await logIn(page, MANAGER_PRAIA);
  });

  // Put back through the API, not the UI, so a broken form cannot leave the price changed.
  test.afterEach(async () => {
    if (!original) return;
    await setPassPrice(
      await tokenFor(MANAGER_PRAIA),
      'ONE_DAY',
      Math.round(Number(original) * 100),
    );
  });

  test('a new 1-day price is used by new purchases at the three hotels @BR3', async ({ page }) => {
    const changed = Number(original) === 13 ? '14.00' : '13.00';

    await setPrice(page, ONE_DAY, changed);

    await expect(
      prices(page).getByText(
        `The ${ONE_DAY} now costs €${changed} at the three hotels. Passes already bought keep their price.`,
      ),
    ).toBeVisible();
    for (const [hotel, manager] of [
      [HOTELS.praia, MANAGER_PRAIA],
      [HOTELS.salinas, MANAGER_SALINAS],
      [HOTELS.centro, MANAGER_CENTRO],
    ] as const) {
      const guest = await guestWithStay(await tokenFor(manager), hotel.id);
      const pass = await buyPass(await guestToken(guest), 'ONE_DAY');
      expect(pass.priceCents).toBe(Math.round(Number(changed) * 100));
    }
  });

  test('a pass already bought keeps its original price', async ({ page }) => {
    const guest = await guestWithStay(await tokenFor(MANAGER_PRAIA), HOTELS.praia.id);
    const bought = await buyPass(await guestToken(guest), 'ONE_DAY');
    const changed = Number(original) === 13 ? '14.00' : '13.00';

    await setPrice(page, ONE_DAY, changed);
    await expect(prices(page).getByText(new RegExp(`^The ${ONE_DAY} now costs`))).toBeVisible();

    expect((await currentPass(await guestToken(guest)))?.priceCents).toBe(bought.priceCents);
  });

  for (const price of ['0', '-5', '500.01']) {
    test(`a price of ${price} is refused`, async ({ page }) => {
      await setPrice(page, ONE_DAY, price);

      await expect(prices(page).getByText('Enter a price from €0.01 to €500.00.')).toBeVisible();
      await expect(prices(page).getByLabel(`Price of the ${ONE_DAY} (€)`)).toHaveAttribute(
        'aria-invalid',
        'true',
      );
    });
  }

  test('the prices form has no serious accessibility violation, in English and Portuguese', async ({
    page,
  }) => {
    await expect(prices(page)).toBeVisible();
    await expectNoSeriousAccessibilityViolations(page);

    await switchLanguage(page, 'pt');
    await expect(page.getByRole('region', { name: 'Preço base dos passes' })).toBeVisible();
    await expectNoSeriousAccessibilityViolations(page);
    await switchLanguage(page, 'en');
  });
});

test.describe('Set the base pass prices, other roles @RIA-121', { annotation: STORY }, () => {
  test('an operator cannot change the prices', async ({ page }) => {
    await logIn(page, OPERATOR);

    await page.goto('/hotel');

    await expect(page.getByText('This area is not part of your role')).toBeVisible();
  });
});
