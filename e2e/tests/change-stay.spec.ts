import { expect, test, type Page } from '@playwright/test';
import { tokenFor } from '../support/api';
import { MANAGER_PRAIA } from '../support/env';
import {
  GUEST_PASSWORD,
  HOTELS,
  lisbonDate,
  newGuestEmail,
  signUp,
  stayAt,
  unique,
} from '../support/guests';
import { expectNoSeriousAccessibilityViolations, logIn } from '../support/pages';

// RIA-1147: the hotel manager checks a guest out early or cancels a stay that has not started.
// Mirrors backend/src/test/resources/features/RIA-1147-check-out-or-cancel-stay.feature.
const STORY = { type: 'requirements', description: 'RIA-1147' };

function stays(page: Page) {
  return page.getByRole('region', { name: 'Stays' });
}

// The newest check-in comes first and the list is paged, so a stay may be on a later page.
async function findButton(page: Page, name: string) {
  const button = stays(page).getByRole('button', { name, exact: true });
  const next = stays(page).getByRole('button', { name: 'Next page' });
  await expect(stays(page).getByRole('listitem').first()).toBeVisible();
  while (!(await button.isVisible()) && (await next.isVisible()) && (await next.isEnabled())) {
    await next.click();
  }
  return button;
}

test.describe('Change a stay @RIA-1147', { annotation: STORY }, () => {
  test('the hotel manager cancels a stay and its code no longer works @BR1', async ({ page }) => {
    const token = await tokenFor(MANAGER_PRAIA);
    const guest = unique('Guest');
    const stay = await stayAt(token, HOTELS.praia.id, lisbonDate(5), lisbonDate(8), guest);
    await logIn(page, MANAGER_PRAIA);

    await (await findButton(page, `Cancel stay: ${guest}`)).click();
    const dialog = page.getByRole('dialog', { name: `Cancel the stay of ${guest}?` });
    await expectNoSeriousAccessibilityViolations(page);
    await dialog.getByRole('button', { name: 'Cancel stay' }).click();

    await expect(
      page.getByText(`The stay of ${guest} is cancelled. Its code no longer works.`),
    ).toBeVisible();
    const response = await signUp(newGuestEmail(), GUEST_PASSWORD, stay.stayCode);
    expect(response.status).toBe(422);
  });

  test('the hotel manager checks a guest out early @BR9', async ({ page }) => {
    const token = await tokenFor(MANAGER_PRAIA);
    const guest = unique('Guest');
    await stayAt(token, HOTELS.praia.id, lisbonDate(-1), lisbonDate(3), guest);
    await logIn(page, MANAGER_PRAIA);

    await (await findButton(page, `Check out early: ${guest}`)).click();
    const dialog = page.getByRole('dialog', { name: `Check out ${guest} today?` });
    await dialog.getByRole('button', { name: 'Check out' }).click();

    await expect(page.getByText(`${guest} now checks out today.`)).toBeVisible();
    await expect(
      stays(page).getByRole('button', { name: `Check out early: ${guest}` }),
    ).toHaveCount(0);
  });
});
