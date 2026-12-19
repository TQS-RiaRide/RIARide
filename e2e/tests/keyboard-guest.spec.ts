import { expect, test, type Locator, type Page } from '@playwright/test';
import { FakeBikes } from '../support/bikes';
import { logIn } from '../support/pages';
import { riderWithPass, stationWithBikes } from '../support/trips';

// QA Manual 5.6 (exploratory charter, T8): a guest books a bike and starts the trip with the
// keyboard only. Every control is reached with Tab and used with Enter, so a missing focus stop,
// a focus trap or a control that only answers the mouse fails here. The log-in uses the same
// helper as the other specs. The "requirements" annotation links each result to the story in Xray.
const STORY = { type: 'requirements', description: 'RIA-90' };

/** Tabs forward until the locator has the focus; fails when it is not reached in 1000 stops. */
async function tabTo(page: Page, target: Locator): Promise<void> {
  for (let stop = 0; stop < 1000; stop += 1) {
    if (await target.evaluate((element) => element === document.activeElement)) return;
    await page.keyboard.press('Tab');
  }
  throw new Error(`The keyboard never reached ${String(target)}`);
}

test.describe('Book and start with the keyboard only @RIA-90', { annotation: STORY }, () => {
  let bikes: FakeBikes;

  test.beforeAll(async () => {
    bikes = await FakeBikes.connect();
  });

  test.afterAll(async () => {
    await bikes.disconnect();
  });

  test('a guest books a bike and unlocks it with Tab and Enter @BR6 @BR11', async ({ page }) => {
    const rider = await riderWithPass();
    const { hub, codes } = await stationWithBikes(bikes, 4, [80]);
    await logIn(page, rider.guest.email, rider.guest.password);

    const hubTab = page.getByRole('tab', { name: new RegExp(`^${hub.name}`) });
    // WAI-ARIA tabs: only the selected tab is a Tab stop; ArrowRight moves along the list.
    await tabTo(page, page.getByRole('tab', { selected: true }));
    for (let step = 0; step < 1000; step += 1) {
      if (await hubTab.evaluate((element) => element === document.activeElement)) break;
      await page.keyboard.press('ArrowRight');
    }
    await expect(hubTab).toBeFocused();
    await expect(hubTab).toHaveAttribute('aria-selected', 'true');

    const book = page.getByRole('button', { name: new RegExp(`^Book ${codes[0]}`) });
    await tabTo(page, book);
    await page.keyboard.press('Enter');
    await expect(page.getByText(new RegExp(`${codes[0]}[\\s\\S]*15 min`))).toBeVisible();

    const unlock = page.getByRole('button', { name: `Unlock ${codes[0]}` });
    await tabTo(page, unlock);
    await page.keyboard.press('Enter');

    await expect(page.getByRole('heading', { level: 1, name: `Riding ${codes[0]}` })).toBeVisible();
  });
});
