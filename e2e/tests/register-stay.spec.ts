import { expect, test, type Page } from '@playwright/test';
import { GUEST_PASSWORD, lisbonDate, newGuestEmail, signUp } from '../support/guests';
import { MANAGER_PRAIA, OPERATOR } from '../support/env';
import { expectNoSeriousAccessibilityViolations, logIn, switchLanguage } from '../support/pages';

// RIA-50: at check-in the hotel manager registers the stay in the hotel backoffice and gets the
// stay code the guest signs up with (BR1). Mirrors backend/src/test/resources/features/
// RIA-50-register-stay.feature; the "requirements" annotation links each result to the story in
// Xray.
const STORY = { type: 'requirements', description: 'RIA-50' };

function stayForm(page: Page) {
  return page.getByRole('region', { name: 'Register a stay' });
}

async function registerStay(
  page: Page,
  guestName: string,
  checkIn: string,
  checkOut: string,
  hotel?: string,
): Promise<void> {
  const form = stayForm(page);
  await form.getByLabel('Guest name').fill(guestName);
  if (hotel) await form.getByLabel('Hotel').selectOption({ label: hotel });
  await form.getByLabel('Check-in').fill(checkIn);
  await form.getByLabel('Check-out').fill(checkOut);
  await form.getByRole('button', { name: 'Register stay' }).click();
}

// The stay code the page announces for the guest, in the form's status message.
async function shownStayCode(page: Page, guestName: string): Promise<string> {
  const result = stayForm(page)
    .getByRole('status')
    .filter({ hasText: `Stay code for ${guestName}` });
  await expect(result).toBeVisible();
  const code = /\b[A-Z0-9]{6,}\b/.exec(await result.innerText())?.[0];
  expect(code, 'a stay code is shown').toBeTruthy();
  return code ?? '';
}

test.describe('Register a stay @RIA-50', { annotation: STORY }, () => {
  test('the hotel manager registers a stay and a unique stay code is generated @BR1', async ({
    page,
  }) => {
    await logIn(page, MANAGER_PRAIA);
    await registerStay(page, 'Rita Almeida', lisbonDate(0), lisbonDate(4), 'Marés Praia');
    const first = await shownStayCode(page, 'Rita Almeida');

    await registerStay(page, 'Tomás Ferreira', lisbonDate(0), lisbonDate(2), 'Marés Praia');
    const second = await shownStayCode(page, 'Tomás Ferreira');

    expect(second).not.toBe(first);
  });

  test('the stay code shown works for the guest to sign up @BR1', async ({ page }) => {
    await logIn(page, MANAGER_PRAIA);
    await registerStay(page, 'Rita Almeida', lisbonDate(0), lisbonDate(3), 'Marés Praia');
    const code = await shownStayCode(page, 'Rita Almeida');

    const response = await signUp(newGuestEmail(), GUEST_PASSWORD, code);

    expect(response.status).toBe(201);
  });

  // Hotel managers carry their hotel in the token's hotel_id claim (CLAUDE.md); manager.praia
  // manages Marés Praia, so the form should not start at another hotel.
  test('the form starts at the hotel the manager manages', async ({ page }) => {
    await logIn(page, MANAGER_PRAIA);

    await expect(stayForm(page).getByLabel('Hotel').locator('option:checked')).toHaveText(
      'Marés Praia',
    );
  });

  test('a manager cannot register a stay at a hotel they do not manage', async ({ page }) => {
    await logIn(page, MANAGER_PRAIA);
    await registerStay(page, 'Rita Almeida', lisbonDate(0), lisbonDate(3), 'Marés Salinas');

    await expect(stayForm(page).getByRole('alert')).toContainText(
      'You can only register stays at the hotel you manage.',
    );
    await expect(page.getByText('Stay code for Rita Almeida')).toHaveCount(0);
  });

  test('the guest name is required', async ({ page }) => {
    await logIn(page, MANAGER_PRAIA);
    await registerStay(page, '', lisbonDate(0), lisbonDate(3), 'Marés Praia');

    await expect(stayForm(page).getByText("Enter the guest's name.")).toBeVisible();
    await expect(stayForm(page).getByLabel('Guest name')).toHaveAttribute('aria-invalid', 'true');
  });

  test('a check-out before the check-in is refused', async ({ page }) => {
    await logIn(page, MANAGER_PRAIA);
    await registerStay(page, 'Rita Almeida', lisbonDate(3), lisbonDate(1), 'Marés Praia');

    await expect(
      stayForm(page).getByText('The check-out must be after the check-in.'),
    ).toBeVisible();
    await expect(stayForm(page).getByLabel('Check-out')).toHaveAttribute('aria-invalid', 'true');
  });

  test('a check-out on the check-in day is refused', async ({ page }) => {
    await logIn(page, MANAGER_PRAIA);
    await registerStay(page, 'Rita Almeida', lisbonDate(1), lisbonDate(1), 'Marés Praia');

    await expect(
      stayForm(page).getByText('The check-out must be after the check-in.'),
    ).toBeVisible();
  });

  test('a user without the hotel manager role cannot open the hotel backoffice @BR1', async ({
    page,
  }) => {
    await logIn(page, OPERATOR);
    await expect(page.getByRole('link', { name: 'Hotel backoffice' })).toHaveCount(0);

    await page.goto('/hotel');

    await expect(page.getByText('This area is not part of your role')).toBeVisible();
    await expect(page.getByRole('region', { name: 'Register a stay' })).toHaveCount(0);
  });

  test('the hotel backoffice has no serious accessibility violation, in English and Portuguese', async ({
    page,
  }) => {
    await logIn(page, MANAGER_PRAIA);
    await registerStay(page, 'Rita Almeida', lisbonDate(0), lisbonDate(3), 'Marés Praia');
    await expect(page.getByText('Stay code for Rita Almeida')).toBeVisible();
    await expectNoSeriousAccessibilityViolations(page);

    await switchLanguage(page, 'pt');
    await expect(
      page.getByRole('heading', { level: 2, name: 'Registar uma estadia' }),
    ).toBeVisible();
    await expectNoSeriousAccessibilityViolations(page);
  });
});
