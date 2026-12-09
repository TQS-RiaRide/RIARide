import { expect } from '@playwright/test';
import { createBdd } from 'playwright-bdd';
import { expectNoSeriousAccessibilityViolations } from '../support/pages';

// Steps of features/RIA-119-switch-language.feature, run by playwright-bdd (`npm test` generates
// the specs first). The "requirements" annotation becomes a JUnit property, so Xray links each
// result to the story named by the feature's tag.
const { Given, When, Then, Before } = createBdd();

// A translation key is dotted words such as "landing.title" or "facts.pass.body".
const RAW_KEY =
  /\b(?:landing|auth|common|ui|shell|guest|fleet|hotel|maintenance|workspaces)\.[a-zA-Z]+/;

Before({ tags: '@RIA-119' }, async ({ $testInfo }) => {
  $testInfo.annotations.push({ type: 'requirements', description: 'RIA-119' });
});

Given('a guest whose browser is in Portuguese opens the home page', async ({ page }) => {
  await page.addInitScript(() => {
    Object.defineProperty(navigator, 'languages', { get: () => ['pt-PT', 'pt'] });
  });
  await page.goto('/');
  await expect(page.getByRole('heading', { level: 1, name: /ao seu ritmo/ })).toBeVisible();
  await expect(page.locator('html')).toHaveAttribute('lang', 'pt');
});

When('the guest chooses English', async ({ page }) => {
  await page.getByLabel('Língua').selectOption('en');
});

Then('all the texts on the page are shown in English', async ({ page }) => {
  await expect(
    page.getByRole('heading', { level: 1, name: 'Vila Ria, at your own pace.' }),
  ).toBeVisible();
  await expect(page.getByRole('link', { name: 'Create an account' })).toBeVisible();
  await expect(page.getByRole('button', { name: 'I have an account' })).toBeVisible();
  await expect(page.getByText('RodaLeve team or Grupo Marés staff?')).toBeVisible();
  await expect(page.locator('html')).toHaveAttribute('lang', 'en');
  await expect(page.getByText(/ao seu ritmo|Crie conta|Tenho conta/)).toHaveCount(0);
});

Then('no translation key is shown', async ({ page }) => {
  expect(await page.locator('body').innerText()).not.toMatch(RAW_KEY);
});

Then('the page has no serious accessibility violation', async ({ page }) => {
  await expectNoSeriousAccessibilityViolations(page);
});
