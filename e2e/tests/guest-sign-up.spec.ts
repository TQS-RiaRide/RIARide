import { expect, test, type Page } from '@playwright/test';
import { tokenFor } from '../support/api';
import { MANAGER_CENTRO } from '../support/env';
import {
  GUEST_PASSWORD,
  HOTELS,
  guestWithStay,
  lisbonDate,
  newGuestEmail,
  stayAt,
} from '../support/guests';
import {
  expectNoSeriousAccessibilityViolations,
  fillKeycloakLogin,
  switchLanguage,
} from '../support/pages';

// RIA-51: a guest creates an account in the web UI with an email, a password and the stay code
// of an active stay (BR1). The scenarios mirror backend/src/test/resources/features/
// RIA-51-guest-sign-up.feature, which checks the rule against the API with a fixed clock; here
// the stays are real dates around today. The "requirements" annotation links each result to the
// story in Xray.
const STORY = { type: 'requirements', description: 'RIA-51' };

async function openSignUpFromLanding(page: Page): Promise<void> {
  await page.goto('/');
  await page.getByRole('link', { name: 'Create an account' }).click();
  await expect(page.getByRole('heading', { level: 1, name: 'Create your account' })).toBeVisible();
}

// Once the account exists the app sends the guest to the login page; logging in with the new
// email and password is what proves the account was created and linked to the stay.
async function expectAccountWorks(page: Page, email: string, password: string): Promise<void> {
  await expect(page.getByRole('heading', { level: 1, name: 'Log in' })).toBeVisible();
  await fillKeycloakLogin(page, email, password);
  await expect(page.getByRole('navigation', { name: 'Main' })).toBeVisible();
}

async function fillSignUp(
  page: Page,
  stayCode: string,
  email: string,
  password: string,
): Promise<void> {
  await page.getByLabel('Stay code').fill(stayCode);
  await page.getByLabel('Email').fill(email);
  await page.getByLabel('Password').fill(password);
  await page.getByRole('button', { name: 'Create account' }).click();
}

test.describe('Guest sign-up with a stay code @RIA-51', { annotation: STORY }, () => {
  let manager: string;

  // Fresh for each test: an access token lasts 5 minutes (riaride-realm.json).
  test.beforeEach(async () => {
    manager = await tokenFor(MANAGER_CENTRO);
  });

  test('a guest with a stay code for an active stay signs up @BR1 @smoke', async ({ page }) => {
    const stay = await stayAt(manager, HOTELS.centro.id, lisbonDate(-2), lisbonDate(2));

    const email = newGuestEmail();

    await openSignUpFromLanding(page);
    await fillSignUp(page, stay.stayCode, email, GUEST_PASSWORD);

    await expectAccountWorks(page, email, GUEST_PASSWORD);
  });

  test('a guest can still sign up on the check-out day @BR1', async ({ page }) => {
    const stay = await stayAt(manager, HOTELS.centro.id, lisbonDate(-3), lisbonDate(0));

    const email = newGuestEmail();

    await openSignUpFromLanding(page);
    await fillSignUp(page, stay.stayCode, email, GUEST_PASSWORD);

    await expectAccountWorks(page, email, GUEST_PASSWORD);
  });

  // RIA-1141: a stay is not active before its check-in day.
  test('a guest cannot sign up before the check-in day @BR1', async ({ page }) => {
    const stay = await stayAt(manager, HOTELS.centro.id, lisbonDate(30), lisbonDate(34));

    await openSignUpFromLanding(page);
    await fillSignUp(page, stay.stayCode, newGuestEmail(), GUEST_PASSWORD);

    await expect(page.getByRole('alert')).toContainText('Your stay starts on');
    await expect(
      page.getByRole('heading', { level: 1, name: 'Create your account' }),
    ).toBeVisible();
  });

  // "A guest with a stay code for an ended stay cannot sign up" (BR1) needs a stay whose
  // check-out has passed. The platform refuses to register a stay that has already ended, and the
  // tests do not change the clock, so that scenario stays in Cucumber (fixed clock) only.

  test('an unknown stay code is refused', async ({ page }) => {
    await openSignUpFromLanding(page);
    await fillSignUp(page, 'NOPE-0000', newGuestEmail(), GUEST_PASSWORD);

    await expect(page.getByRole('alert')).toContainText(
      'This stay code is not valid. Check it with the front desk.',
    );
    await expect(
      page.getByRole('heading', { level: 1, name: 'Create your account' }),
    ).toBeVisible();
  });

  test('an email that already has an account is refused', async ({ page }) => {
    const existing = await guestWithStay(manager, HOTELS.centro.id);
    const stay = await stayAt(manager, HOTELS.centro.id);

    await openSignUpFromLanding(page);
    await fillSignUp(page, stay.stayCode, existing.email, GUEST_PASSWORD);

    await expect(page.getByRole('alert')).toContainText(
      'There is already an account with this email. Log in instead.',
    );
  });

  // WCAG 2.1 3.3.1 (QA Manual 3.4): each field in error is identified and described in text.
  test('an empty form marks every field it needs and says why', async ({ page }) => {
    await openSignUpFromLanding(page);
    await page.getByRole('button', { name: 'Create account' }).click();

    await expect(page.getByLabel('Stay code')).toHaveAttribute('aria-invalid', 'true');
    await expect(page.getByLabel('Email')).toHaveAttribute('aria-invalid', 'true');
    await expect(page.getByLabel('Password')).toHaveAttribute('aria-invalid', 'true');
    await expect(page.getByText('Enter the stay code from the front desk.')).toBeVisible();
    await expect(page.getByText('Enter a valid email address.')).toBeVisible();
    await expect(page.getByText('The password needs at least 8 characters.')).toBeVisible();
  });

  test('a malformed email is refused before anything is sent', async ({ page }) => {
    const stay = await stayAt(manager, HOTELS.centro.id);
    const requests: string[] = [];
    page.on('request', (request) => {
      if (request.url().includes('/api/v1/guests')) requests.push(request.url());
    });

    await openSignUpFromLanding(page);
    await fillSignUp(page, stay.stayCode, 'rita.almeida@', GUEST_PASSWORD);

    await expect(page.getByText('Enter a valid email address.')).toBeVisible();
    await expect(page.getByLabel('Email')).toHaveAttribute('aria-invalid', 'true');
    expect(requests).toEqual([]);
  });

  test('a password of 7 characters is refused and one of 8 is accepted', async ({ page }) => {
    const stay = await stayAt(manager, HOTELS.centro.id);

    await openSignUpFromLanding(page);
    await fillSignUp(page, stay.stayCode, newGuestEmail(), 'Ria-202');
    await expect(page.getByText('The password needs at least 8 characters.')).toBeVisible();
    await expect(page.getByLabel('Password')).toHaveAttribute('aria-invalid', 'true');

    await page.getByLabel('Password').fill('Ria-2026');
    await page.getByRole('button', { name: 'Create account' }).click();
    await expect(page.getByRole('heading', { level: 1, name: 'Log in' })).toBeVisible();
  });

  test('a guest signs up with the keyboard only', async ({ page }) => {
    const stay = await stayAt(manager, HOTELS.centro.id);
    await page.goto('/sign-up');
    await expect(
      page.getByRole('heading', { level: 1, name: 'Create your account' }),
    ).toBeVisible();

    const email = newGuestEmail();
    await page.getByLabel('Stay code').focus();
    await page.keyboard.type(stay.stayCode);
    await page.keyboard.press('Tab');
    await expect(page.getByLabel('Email')).toBeFocused();
    await page.keyboard.type(email);
    await page.keyboard.press('Tab');
    await expect(page.getByLabel('Password')).toBeFocused();
    await page.keyboard.type(GUEST_PASSWORD);
    await page.keyboard.press('Enter');

    await expectAccountWorks(page, email, GUEST_PASSWORD);
  });

  test('the sign-up page has no serious accessibility violation, in English and Portuguese', async ({
    page,
  }) => {
    await page.goto('/');
    await expectNoSeriousAccessibilityViolations(page);
    await page.goto('/sign-up');
    await expect(
      page.getByRole('heading', { level: 1, name: 'Create your account' }),
    ).toBeVisible();
    await page.getByRole('button', { name: 'Create account' }).click();
    await expectNoSeriousAccessibilityViolations(page);

    await page.goto('/');
    await switchLanguage(page, 'pt');
    await page.goto('/sign-up');
    await expect(page.getByRole('heading', { level: 1, name: 'Crie a sua conta' })).toBeVisible();
    await expectNoSeriousAccessibilityViolations(page);
  });
});
