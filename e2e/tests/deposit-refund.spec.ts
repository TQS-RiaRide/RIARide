import { expect, test, type Page } from '@playwright/test';
import { tokenFor } from '../support/api';
import { MANAGER_PRAIA } from '../support/env';
import { HOTELS, guestWithStay } from '../support/guests';
import {
  expectNoRawTranslationKeys,
  expectNoSeriousAccessibilityViolations,
  logIn,
  switchLanguage,
} from '../support/pages';

// RIA-114 (BR5): the Charges section on the Trips page shows what happened to the deposit of a
// closed pass (full refund, partial refund after unpaid overtime, withheld, or failed refund).
// The Compose stack clock cannot be fast-forwarded past a stay end, so GET /api/v1/passes is
// fulfilled with a closed pass matching PassResponse. Backend deposit settlement is covered by
// DepositSettlementServiceTest, DepositRefundJobTest and Cucumber.
const STORY = { type: 'requirements', description: 'RIA-114' };

interface MockPass {
  id: string;
  passType: 'STAY';
  status: 'CLOSED';
  priceCents: number;
  depositCents: number;
  currency: 'EUR';
  activatedAt: string;
  expiresAt: string;
  stayEndsAt: string;
  depositStatus: 'REFUNDED' | 'WITHHELD' | 'REFUND_FAILED';
  depositRefundedCents: number | null;
}

function closedPass(overrides: Partial<MockPass> = {}): MockPass {
  return {
    id: '00000000-0000-0000-0000-00000000d001',
    passType: 'STAY',
    status: 'CLOSED',
    priceCents: 4000,
    depositCents: 5000,
    currency: 'EUR',
    activatedAt: '2026-11-26T10:00:00Z',
    expiresAt: '2026-11-29T23:59:00Z',
    stayEndsAt: '2026-11-29T23:59:00Z',
    depositStatus: 'REFUNDED',
    depositRefundedCents: 5000,
    ...overrides,
  };
}

async function openTripsWithPasses(page: Page, passes: MockPass[]) {
  const guest = await guestWithStay(await tokenFor(MANAGER_PRAIA), HOTELS.praia.id);
  await page.route('**/api/v1/passes', (route) => {
    if (route.request().method() === 'GET') {
      return route.fulfill({ json: passes });
    }
    return route.continue();
  });
  await logIn(page, guest.email, guest.password);
  await page.getByRole('navigation', { name: 'Main' }).getByRole('link', { name: 'Trips' }).click();
  await expect(page.getByRole('heading', { name: 'Your trips' })).toBeVisible();
  return page.getByRole('region', { name: 'Charges' });
}

test.describe('Deposit refund in charges @RIA-114', { annotation: STORY }, () => {
  test('shows a full deposit refund in English and Portuguese @BR5', async ({ page }) => {
    const charges = await openTripsWithPasses(page, [closedPass()]);

    await expect(charges).toContainText('Stay pass');
    await expect(charges).toContainText('€40.00');
    await expect(charges).toContainText('Pass ended');
    await expect(charges).toContainText('€50.00');
    await expect(charges).toContainText('Refunded €50.00');
    await expectNoRawTranslationKeys(page);
    await expectNoSeriousAccessibilityViolations(page);

    await switchLanguage(page, 'pt');
    const ptCharges = page.getByRole('region', { name: 'Pagamentos' });
    await expect(ptCharges).toContainText('Devolvida');
    await expect(ptCharges).toContainText('50,00');
    await expectNoRawTranslationKeys(page);
    await expectNoSeriousAccessibilityViolations(page);
  });

  test('shows a partial deposit refund after unpaid overtime @BR5', async ({ page }) => {
    const charges = await openTripsWithPasses(page, [
      closedPass({ depositStatus: 'REFUNDED', depositRefundedCents: 4600 }),
    ]);

    await expect(charges).toContainText('Refunded €46.00');
    await expect(charges).toContainText('€50.00');
    await expectNoRawTranslationKeys(page);
  });

  test('shows withheld and failed deposit refund states @BR5', async ({ page }) => {
    const charges = await openTripsWithPasses(page, [
      closedPass({
        id: '00000000-0000-0000-0000-00000000d002',
        depositStatus: 'WITHHELD',
        depositRefundedCents: null,
      }),
      closedPass({
        id: '00000000-0000-0000-0000-00000000d003',
        depositStatus: 'REFUND_FAILED',
        depositRefundedCents: null,
      }),
    ]);

    await expect(charges).toContainText('Withheld');
    await expect(charges).toContainText('Refund failed');
    await expectNoRawTranslationKeys(page);
  });
});
