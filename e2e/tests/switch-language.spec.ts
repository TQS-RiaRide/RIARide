import { expect, test, type Page } from '@playwright/test';
import { GUEST, MANAGER_PRAIA, OPERATOR, TECHNICIAN } from '../support/env';
import {
  expectNoRawTranslationKeys,
  expectNoSeriousAccessibilityViolations,
  logIn,
  switchLanguage,
} from '../support/pages';

// RIA-119: a guest chooses English (or Portuguese) and every text on the main screens is in that
// language, with no raw translation key shown. Acceptance criterion (Jira): "Given a guest on the
// home page, when they choose English, then all texts are shown in English." The headings come
// from frontend/src/locales/<language>/*.json. The "requirements" annotation links each result to
// the story in Xray.
const STORY = { type: 'requirements', description: 'RIA-119' };

const SCREENS: { name: string; user: string | null; en: string; pt: string }[] = [
  {
    name: 'landing page',
    user: null,
    en: 'Vila Ria, at your own pace.',
    pt: 'Vila Ria, ao seu ritmo.',
  },
  { name: 'guest home', user: GUEST, en: 'Bikes', pt: 'Bicicletas' },
  { name: 'fleet dashboard', user: OPERATOR, en: 'Fleet', pt: 'Frota' },
  {
    name: 'maintenance tickets',
    user: TECHNICIAN,
    en: 'Maintenance tickets',
    pt: 'Pedidos de manutenção',
  },
  {
    name: 'hotel backoffice',
    user: MANAGER_PRAIA,
    en: 'Hotel backoffice',
    pt: 'Backoffice do hotel',
  },
];

// A guest whose browser asks for Portuguese opens the home page, which follows the browser.
async function openHomeWithAPortugueseBrowser(page: Page): Promise<void> {
  await page.addInitScript(() => {
    Object.defineProperty(navigator, 'languages', { get: () => ['pt-PT', 'pt'] });
  });
  await page.goto('/');
  await expect(page.getByRole('heading', { level: 1, name: /ao seu ritmo/ })).toBeVisible();
  await expect(page.locator('html')).toHaveAttribute('lang', 'pt');
}

async function open(page: Page, user: string | null): Promise<void> {
  if (user) {
    await logIn(page, user);
  } else {
    await page.goto('/');
  }
}

test.describe('Switch language @RIA-119', { annotation: STORY }, () => {
  test('a guest chooses English on the home page', async ({ page }) => {
    await openHomeWithAPortugueseBrowser(page);

    await page.getByLabel('Língua').selectOption('en');

    await expect(
      page.getByRole('heading', { level: 1, name: 'Vila Ria, at your own pace.' }),
    ).toBeVisible();
    await expect(page.getByRole('link', { name: 'Create an account' })).toBeVisible();
    await expect(page.getByRole('button', { name: 'I have an account' })).toBeVisible();
    await expect(page.getByText('RodaLeve team or Grupo Marés staff?')).toBeVisible();
    await expect(page.locator('html')).toHaveAttribute('lang', 'en');
    await expect(page.getByText(/ao seu ritmo|Crie conta|Tenho conta/)).toHaveCount(0);
    await expectNoRawTranslationKeys(page);
  });

  test('the home page has no serious accessibility violation in either language', async ({
    page,
  }) => {
    await openHomeWithAPortugueseBrowser(page);
    await expectNoSeriousAccessibilityViolations(page);

    await page.getByLabel('Língua').selectOption('en');

    await expect(page.locator('html')).toHaveAttribute('lang', 'en');
    await expectNoSeriousAccessibilityViolations(page);
  });

  for (const screen of SCREENS) {
    test(`the ${screen.name} is all in Portuguese and back in English`, async ({ page }) => {
      await open(page, screen.user);
      await expect(page.getByRole('heading', { name: screen.en }).first()).toBeVisible();

      await switchLanguage(page, 'pt');
      await expect(page.getByRole('heading', { name: screen.pt }).first()).toBeVisible();
      await expectNoRawTranslationKeys(page);

      await switchLanguage(page, 'en');
      await expect(page.getByRole('heading', { name: screen.en }).first()).toBeVisible();
      await expectNoRawTranslationKeys(page);
    });
  }

  test('the chosen language is kept after a reload', async ({ page }) => {
    await logIn(page, GUEST);
    await switchLanguage(page, 'pt');

    await page.reload();

    await expect(page.locator('html')).toHaveAttribute('lang', /^pt/);
    await expect(page.getByRole('heading', { name: 'Bicicletas' })).toBeVisible();
  });

  test('the language chosen on the landing page carries over to the login page', async ({
    page,
  }) => {
    await page.goto('/');
    await switchLanguage(page, 'pt');

    await page.getByRole('button', { name: 'Entrar', exact: true }).click();

    await expect(page.getByRole('heading', { level: 1 })).toHaveText('Entrar');
  });

  test('the sign-up page can be read in Portuguese', async ({ page }) => {
    await page.goto('/');
    await switchLanguage(page, 'pt');

    await page.goto('/sign-up');

    await expect(page.getByRole('heading', { level: 1, name: 'Crie a sua conta' })).toBeVisible();
    await expectNoRawTranslationKeys(page);
  });
});
