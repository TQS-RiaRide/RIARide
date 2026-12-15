import { expect, test, type Browser, type BrowserContext, type Page } from '@playwright/test';
import { tokenFor } from '../support/api';
import { FakeBikes } from '../support/bikes';
import { OPERATOR } from '../support/env';
import { currentPass, vehiclesAt, type Hub } from '../support/guests';
import { logIn } from '../support/pages';
import { endInUi, riderWithPass, stationWithBikes, type Rider } from '../support/trips';

// Contention and failure: what a guest sees when another guest takes the bike first, when a tap
// arrives twice, when the network or the backend fails, and when the same trip is open in two
// tabs. The platform settles who gets a bike in the database (StartTripApiIT, EndTripApiIT); these
// tests check what the guest is told and that nothing is sent twice to the bike. The tests answer
// for their bikes over MQTT (support/bikes.ts), so the UNLOCK commands they count are the
// platform's own.
const START = { type: 'requirements', description: 'RIA-54' };

const NOT_AVAILABLE = 'This bike is not available now. Choose another bike.';
const BIKES_NOT_LOADED = 'We could not load the bikes. Showing the last list we had.';

/** The bike list of the hub in a page of a guest who is logged in. */
async function openHub(page: Page, rider: Rider, hub: Hub): Promise<void> {
  await logIn(page, rider.guest.email, rider.guest.password);
  await page.getByRole('tab', { name: new RegExp(`^${hub.name}`) }).click();
}

/** A guest's own browser: its own cookies and storage, so two guests never share a session. */
async function guestPage(
  browser: Browser,
  rider: Rider,
  hub: Hub,
): Promise<{ context: BrowserContext; page: Page }> {
  const context = await browser.newContext();
  const page = await context.newPage();
  await openHub(page, rider, hub);
  return { context, page };
}

function unlockCommandsFor(bikes: FakeBikes, code: string): number {
  return bikes.commands.filter((c) => c.code === code && c.command === 'UNLOCK').length;
}

test.describe('Contention and failure @RIA-54', { annotation: START }, () => {
  let bikes: FakeBikes;

  test.beforeAll(async () => {
    bikes = await FakeBikes.connect();
  });

  test.afterAll(async () => {
    await bikes.disconnect();
  });

  test('two guests unlock the same bike at once: one rides and the other is told it is not available @BR6', async ({
    browser,
  }) => {
    const first = await riderWithPass();
    const second = await riderWithPass();
    const { hub, codes } = await stationWithBikes(bikes, 4, [80]);
    const [code] = codes;
    const a = await guestPage(browser, first, hub);
    const b = await guestPage(browser, second, hub);
    try {
      const unlockA = a.page.getByRole('button', { name: `Unlock ${code}` });
      const unlockB = b.page.getByRole('button', { name: `Unlock ${code}` });
      await expect(unlockA).toBeVisible();
      await expect(unlockB).toBeVisible();

      await Promise.all([unlockA.click(), unlockB.click()]);

      const riding = (page: Page) =>
        page.getByRole('heading', { level: 1, name: new RegExp(`^(Unlocking|Riding) ${code}`) });
      const refused = (page: Page) => page.getByText(NOT_AVAILABLE);
      await expect(riding(a.page).or(refused(a.page))).toBeVisible();
      await expect(riding(b.page).or(refused(b.page))).toBeVisible();
      const aRides = await riding(a.page).isVisible();
      const bRides = await riding(b.page).isVisible();
      expect([aRides, bRides].filter(Boolean)).toHaveLength(1);
      const [winner, loser] = aRides ? [first, second] : [second, first];
      const loserPage = aRides ? b.page : a.page;
      await expect(refused(loserPage)).toBeVisible();

      await expect(
        (aRides ? a.page : b.page).getByRole('heading', { level: 1, name: `Riding ${code}` }),
      ).toBeVisible();
      expect(unlockCommandsFor(bikes, code)).toBe(1);
      expect((await currentPass(winner.token))?.status).toBe('ACTIVE');
      expect((await currentPass(loser.token))?.status).toBe('INACTIVE');
    } finally {
      await a.context.close();
      await b.context.close();
    }
  });

  test('a double tap on Unlock starts one trip and sends the bike one command', async ({
    page,
  }) => {
    const rider = await riderWithPass();
    const { hub, codes } = await stationWithBikes(bikes, 4, [80]);
    const [code] = codes;
    await openHub(page, rider, hub);

    await page.getByRole('button', { name: `Unlock ${code}` }).dblclick();

    // Whatever the screen shows, the platform started one trip: the pass is active, the bike left
    // its hub and was unlocked once.
    await expect.poll(async () => (await currentPass(rider.token))?.status).toBe('ACTIVE');
    const operator = await tokenFor(OPERATOR);
    await expect
      .poll(async () => (await vehiclesAt(operator, hub.id)).map((v) => v.code))
      .not.toContain(code);
    expect(unlockCommandsFor(bikes, code)).toBe(1);
  });

  // Known defect, not fixed here: the button stays enabled while the start is pending, so a double
  // tap sends two requests (202 and 409). In about 3 runs of 8 the 409 comes back last, and the
  // guest stays on the bikes with "This bike is not available now" although the trip started.
  test.fixme('a double tap on Unlock takes the guest to the trip with no error', async ({
    page,
  }) => {
    const rider = await riderWithPass();
    const { hub, codes } = await stationWithBikes(bikes, 4, [80]);
    const [code] = codes;
    await openHub(page, rider, hub);

    await page.getByRole('button', { name: `Unlock ${code}` }).dblclick();

    await expect(page.getByRole('heading', { level: 1, name: `Riding ${code}` })).toBeVisible();
    await expect(page.getByText(NOT_AVAILABLE)).toHaveCount(0);
  });

  test('a backend error on unlock tells the guest, sends nothing to the bike and a retry works', async ({
    page,
  }) => {
    const rider = await riderWithPass();
    const { hub, codes } = await stationWithBikes(bikes, 4, [80]);
    const [code] = codes;
    await openHub(page, rider, hub);
    await page.route('**/api/v1/trips', (route) =>
      route.request().method() === 'POST'
        ? route.fulfill({
            status: 500,
            contentType: 'application/problem+json',
            body: JSON.stringify({ title: 'Internal Server Error', status: 500 }),
          })
        : route.fallback(),
    );

    await page.getByRole('button', { name: `Unlock ${code}` }).click();

    await expect(page.getByText('Something went wrong. Try again.')).toBeVisible();
    await expect(page.getByRole('heading', { level: 1, name: /^(Unlocking|Riding) / })).toHaveCount(
      0,
    );
    expect(unlockCommandsFor(bikes, code)).toBe(0);

    await page.unroute('**/api/v1/trips');
    await page.getByRole('button', { name: `Unlock ${code}` }).click();
    await expect(page.getByRole('heading', { level: 1, name: `Riding ${code}` })).toBeVisible();
    expect(unlockCommandsFor(bikes, code)).toBe(1);
  });

  test('a request that never reaches the platform tells the guest to check the connection', async ({
    page,
  }) => {
    const rider = await riderWithPass();
    const { hub, codes } = await stationWithBikes(bikes, 4, [80]);
    const [code] = codes;
    await openHub(page, rider, hub);
    await page.route('**/api/v1/trips', (route) =>
      route.request().method() === 'POST' ? route.abort('failed') : route.fallback(),
    );

    await page.getByRole('button', { name: `Unlock ${code}` }).click();

    await expect(
      page.getByText('We could not reach RiaRide. Check your connection and try again.'),
    ).toBeVisible();
    expect(unlockCommandsFor(bikes, code)).toBe(0);

    await page.unroute('**/api/v1/trips');
    await page.getByRole('button', { name: `Unlock ${code}` }).click();
    await expect(page.getByRole('heading', { level: 1, name: `Riding ${code}` })).toBeVisible();
  });

  test('the bike list says when it could not refresh, keeps the last list and recovers', async ({
    page,
  }) => {
    test.setTimeout(90_000);
    const rider = await riderWithPass();
    const { hub, codes } = await stationWithBikes(bikes, 4, [80]);
    const [code] = codes;
    await openHub(page, rider, hub);
    await expect(page.getByRole('button', { name: `Unlock ${code}` })).toBeVisible();
    const vehicles = '**/api/v1/hubs/*/vehicles*';
    await page.route(vehicles, (route) => route.fulfill({ status: 503, body: '' }));

    // The list refreshes every 15 s; the last list stays on screen meanwhile.
    await expect(page.getByText(BIKES_NOT_LOADED)).toBeVisible({ timeout: 30_000 });
    await expect(page.getByRole('button', { name: `Unlock ${code}` })).toBeVisible();

    await page.unroute(vehicles);

    await expect(page.getByText(BIKES_NOT_LOADED)).toBeHidden({ timeout: 30_000 });
    await page.getByRole('button', { name: `Unlock ${code}` }).click();
    await expect(page.getByRole('heading', { level: 1, name: `Riding ${code}` })).toBeVisible();
  });

  test('a trip ended in another tab shows as ended in this one', async ({ page, context }) => {
    test.setTimeout(90_000);
    const rider = await riderWithPass();
    const { hub, codes } = await stationWithBikes(bikes, 4, [80]);
    const [code] = codes;
    await openHub(page, rider, hub);
    await page.getByRole('button', { name: `Unlock ${code}` }).click();
    await expect(page.getByRole('heading', { level: 1, name: `Riding ${code}` })).toBeVisible();
    const otherTab = await context.newPage();
    await otherTab.goto(page.url());
    await expect(otherTab.getByRole('heading', { level: 1, name: `Riding ${code}` })).toBeVisible();

    await endInUi(otherTab, hub);

    await expect(page.getByRole('heading', { level: 1, name: `Ended ${code}` })).toBeVisible({
      timeout: 30_000,
    });
    await expect(page.getByRole('button', { name: 'End trip' })).toHaveCount(0);
  });

  test('a session that is gone sends the guest back to the log-in page', async ({
    page,
    context,
  }) => {
    const rider = await riderWithPass();
    const { hub } = await stationWithBikes(bikes, 4, [80]);
    await openHub(page, rider, hub);

    await context.clearCookies();
    await page.evaluate(() => {
      window.localStorage.clear();
      window.sessionStorage.clear();
    });
    await page.reload();

    await expect(page.getByRole('button', { name: 'Log in', exact: true })).toBeVisible();
    await expect(page.getByRole('navigation', { name: 'Main' })).toHaveCount(0);
  });
});
