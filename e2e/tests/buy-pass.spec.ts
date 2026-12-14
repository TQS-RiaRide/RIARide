import { expect, test, type Page } from '@playwright/test';
import { passPrices, tokenFor } from '../support/api';
import { MANAGER_CENTRO, MANAGER_PRAIA } from '../support/env';
import {
  HOTELS,
  buyPass,
  currentPass,
  guestToken,
  guestWithStay,
  type Guest,
} from '../support/guests';
import { expectNoSeriousAccessibilityViolations, logIn, switchLanguage } from '../support/pages';
import { passCard } from '../support/trips';

// RIA-52: a guest buys a pass in the web UI with a Stripe test card; the price and the deposit
// are charged and the pass is created but not active until the first trip (BR3, BR4, BR5).
// Mirrors RIA-52-buy-a-pass.feature. Needs a Stripe test mode key in the stack
// (STRIPE_SECRET_KEY, e2e/README.md). The "requirements" annotation links each result to the
// story in Xray.
const STORY = { type: 'requirements', description: 'RIA-52' };

const PASSES = [
  { type: 'ONE_DAY', name: '1-day pass' },
  { type: 'THREE_DAY', name: '3-day pass' },
  { type: 'STAY', name: 'Stay pass' },
] as const;

function buyDialog(page: Page) {
  return page.getByRole('dialog', { name: 'Choose your pass' });
}

async function openBuyDialog(page: Page, guest: Guest): Promise<void> {
  await logIn(page, guest.email, guest.password);
  await page.getByRole('button', { name: /^Buy a pass/ }).click();
  await expect(buyDialog(page)).toBeVisible();
}

async function pay(page: Page, passName: string, card = 'Visa ending 4242'): Promise<void> {
  const dialog = buyDialog(page);
  await dialog.getByRole('radio', { name: new RegExp(`^${passName}`) }).check();
  await dialog.getByLabel('Test card').selectOption({ label: card });
  await dialog.getByRole('button', { name: 'Pay and get the pass' }).click();
}

/** "€10.00" → 1000 cents. */
function cents(text: string): number {
  const amount = /€\s?(\d+(?:[.,]\d{2})?)/.exec(text)?.[1] ?? 'NaN';
  return Math.round(Number(amount.replace(',', '.')) * 100);
}

test.describe('Buy a pass @RIA-52', { annotation: STORY }, () => {
  let manager: string;

  // Fresh for each test: an access token lasts 5 minutes (riaride-realm.json).
  test.beforeEach(async () => {
    manager = await tokenFor(MANAGER_PRAIA);
  });

  test('a guest buys a stay pass and it is not active yet @BR3 @BR4 @BR5 @smoke', async ({
    page,
  }) => {
    const guest = await guestWithStay(manager, HOTELS.praia.id);
    await openBuyDialog(page, guest);

    await pay(page, 'Stay pass');

    await expect(page.getByText('Stay pass bought.')).toBeVisible();
    await expect(buyDialog(page)).toBeHidden();
    const card = passCard(page);
    await expect(card).toContainText('Stay pass');
    await expect(card).toContainText('Not started');
    expect((await currentPass(await guestToken(guest)))?.status).toBe('INACTIVE');
  });

  for (const pass of PASSES) {
    test(`the ${pass.name} charges its price plus the deposit @BR3 @BR5`, async ({ page }) => {
      const guest = await guestWithStay(manager, HOTELS.praia.id);
      await openBuyDialog(page, guest);
      const dialog = buyDialog(page);

      await dialog.getByRole('radio', { name: new RegExp(`^${pass.name}`) }).check();

      // The radio's accessible name ends with the price: "1-day pass … €10.00".
      const price = cents(
        await dialog.getByRole('radio', { name: new RegExp(`^${pass.name}`) }).ariaSnapshot(),
      );
      const deposit = cents(
        await dialog
          .getByRole('paragraph')
          .filter({ hasText: /^Deposit/ })
          .innerText(),
      );
      const total = cents(
        await dialog
          .getByRole('paragraph')
          .filter({ hasText: /^Charged today/ })
          .innerText(),
      );
      // The price shown is the group's base price for this pass type (BR3), not just any amount.
      const base = (await passPrices()).find((p) => p.passType === pass.type);
      expect(price).toBe(base?.priceCents);
      expect(deposit).toBeGreaterThan(0);
      expect(total).toBe(price + deposit);
    });
  }

  test('the guest buys a 1-day pass with a Mastercard', async ({ page }) => {
    const guest = await guestWithStay(manager, HOTELS.praia.id);
    await openBuyDialog(page, guest);

    await pay(page, '1-day pass', 'Mastercard ending 4444');

    await expect(page.getByText('1-day pass bought.')).toBeVisible();
    expect((await currentPass(await guestToken(guest)))?.passType).toBe('ONE_DAY');
  });

  test('no pass is created when the card is declined @BR5', async ({ page }) => {
    const guest = await guestWithStay(manager, HOTELS.praia.id);
    await openBuyDialog(page, guest);

    await pay(page, 'Stay pass', 'Card that is declined');

    await expect(buyDialog(page).getByRole('alert')).toContainText(
      'The card was declined and nothing was charged. Try another card.',
    );
    expect(await currentPass(await guestToken(guest))).toBeNull();
    await buyDialog(page).getByRole('button', { name: 'Close' }).click();
    await expect(page.getByRole('heading', { name: 'No pass yet' })).toBeVisible();
  });

  test('after a declined card the guest pays with another card', async ({ page }) => {
    const guest = await guestWithStay(manager, HOTELS.praia.id);
    await openBuyDialog(page, guest);
    await pay(page, 'Stay pass', 'Card that is declined');
    await expect(buyDialog(page).getByRole('alert')).toBeVisible();

    await pay(page, 'Stay pass', 'Visa ending 4242');

    await expect(page.getByText('Stay pass bought.')).toBeVisible();
  });

  test('a guest with a pass that has not ended is not offered another', async ({ page }) => {
    const guest = await guestWithStay(manager, HOTELS.praia.id);
    await buyPass(await guestToken(guest), 'STAY');

    await logIn(page, guest.email, guest.password);

    await expect(passCard(page)).toContainText('Stay pass');
    await expect(page.getByRole('button', { name: /^Buy a pass/ })).toHaveCount(0);
  });

  test('the prices are the same at every hotel of the group @BR3', async ({ browser }) => {
    const prices: string[] = [];
    for (const [hotel, managerUser] of [
      [HOTELS.praia, MANAGER_PRAIA],
      [HOTELS.centro, MANAGER_CENTRO],
    ] as const) {
      const guest = await guestWithStay(await tokenFor(managerUser), hotel.id);
      const context = await browser.newContext();
      const page = await context.newPage();
      await openBuyDialog(page, guest);
      prices.push(await buyDialog(page).getByRole('radiogroup', { name: 'Pass type' }).innerText());
      await context.close();
    }

    expect(prices[1]).toBe(prices[0]);
  });

  test('the pass dialog has no serious accessibility violation, in English and Portuguese', async ({
    page,
  }) => {
    const guest = await guestWithStay(manager, HOTELS.praia.id);
    await openBuyDialog(page, guest);
    await expectNoSeriousAccessibilityViolations(page);
    await buyDialog(page).getByRole('button', { name: 'Close' }).click();

    await switchLanguage(page, 'pt');
    await page.getByRole('button', { name: /^Comprar passe/ }).click();
    await expect(page.getByRole('dialog', { name: 'Escolha o seu passe' })).toBeVisible();
    await expectNoSeriousAccessibilityViolations(page);
  });
});
