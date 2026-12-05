import { expect, test, type Page } from '@playwright/test';
import { GUEST } from '../support/env';
import { expectNoSeriousAccessibilityViolations, logIn } from '../support/pages';

// RIA-119: a guest with a Portuguese browser opens the home page, chooses English and every text
// is shown in English, on the main screens, with no raw translation key (T4), and axe passes in
// both languages (T8). The same keys in both translation files are covered by Vitest. The
// "requirements" annotation becomes a JUnit property, so Xray links each result to the story.
const STORY = { type: 'requirements', description: 'RIA-119' };

// A translation key is dotted words such as "landing.title" or "facts.pass.body".
const RAW_KEY =
  /\b(?:landing|auth|common|ui|shell|guest|fleet|hotel|maintenance|workspaces)\.[a-zA-Z]+/;

async function expectNoRawKey(page: Page): Promise<void> {
  expect(await page.locator('body').innerText()).not.toMatch(RAW_KEY);
}

test.describe('Switch language @RIA-119', { annotation: STORY }, () => {
  test.describe('a guest whose browser is in Portuguese', () => {
    test.use({ locale: 'pt-PT' });

    test('opens the home page in Portuguese and chooses English', async ({ page }) => {
      await page.goto('/');
      await expect(page.getByRole('heading', { level: 1, name: /ao seu ritmo/ })).toBeVisible();
      await expect(page.locator('html')).toHaveAttribute('lang', 'pt');
      await expectNoRawKey(page);
      await expectNoSeriousAccessibilityViolations(page);

      await page.getByLabel('Língua').selectOption('en');

      await expect(
        page.getByRole('heading', { level: 1, name: 'Vila Ria, at your own pace.' }),
      ).toBeVisible();
      await expect(page.getByRole('link', { name: 'Create an account' })).toBeVisible();
      await expect(page.getByRole('button', { name: 'I have an account' })).toBeVisible();
      await expect(page.getByText('RodaLeve team or Grupo Marés staff?')).toBeVisible();
      await expect(page.locator('html')).toHaveAttribute('lang', 'en');
      await expect(page.getByText(/ao seu ritmo|Crie conta|Tenho conta/)).toHaveCount(0);
      await expectNoRawKey(page);
      await expectNoSeriousAccessibilityViolations(page);
    });

    test('keeps English on the sign-up page and after a reload', async ({ page }) => {
      await page.goto('/');
      await page.getByLabel('Língua').selectOption('en');

      await page.getByRole('link', { name: 'Create an account' }).click();
      await expect(page.getByRole('heading', { name: 'Create your account' })).toBeVisible();
      await expectNoRawKey(page);
      await expectNoSeriousAccessibilityViolations(page);

      await page.reload();
      await expect(page.getByRole('heading', { name: 'Create your account' })).toBeVisible();
    });
  });

  test('a logged-in guest sees the main screens in both languages, with no raw key', async ({
    page,
  }) => {
    await logIn(page, GUEST);
    await expectNoRawKey(page);
    await expectNoSeriousAccessibilityViolations(page);

    await page.getByLabel('Language').selectOption('pt');
    await expect(page.getByLabel('Língua')).toHaveValue('pt');
    await expectNoRawKey(page);
    await expectNoSeriousAccessibilityViolations(page);

    await page.getByLabel('Língua').selectOption('en');
    await expect(page.getByLabel('Language')).toHaveValue('en');
    await expectNoRawKey(page);
  });
});
