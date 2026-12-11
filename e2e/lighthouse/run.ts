// Lighthouse on the guest pages (RIA-1117, QA Manual 5.4): the real production image of the web
// UI, served by nginx in the Compose stack, with a real Keycloak login. Run it after the
// Playwright tests, against the same stack: `npm run lighthouse`.
//
// Lighthouse's default settings emulate a mid-range phone on a slow 4G network, which suits the
// guest pages: guests use them on their phones. Each page must score at least the budgets below
// for accessibility and performance; best practices and SEO are reported, not checked. The HTML
// report of each page, and a summary, go to lighthouse-report/.
//
// Lighthouse opens a tab of its own for each page. The browser is a persistent context, so that
// tab shares its cookies: once the guest has logged in, the app finds the Keycloak session with
// its silent check and the guest pages open logged in. The HTTP cache is cleared before each
// page, so each one is measured as a first visit.
import { chromium, type BrowserContext } from '@playwright/test';
import lighthouse from 'lighthouse';
import { mkdirSync, mkdtempSync, rmSync, writeFileSync, appendFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { APP_URL, GUEST, KEYCLOAK_URL, devUserPassword } from '../support/env.ts';

const BUDGETS: Record<string, number> = { accessibility: 0.95, performance: 0.8 };
const CATEGORIES = ['performance', 'accessibility', 'best-practices', 'seo'];
const PORT = 9333;
const OUT = 'lighthouse-report';

// Keycloak's login page, drawn with the app's components (frontend/src/keycloak-theme). The
// realm requires PKCE, so the request carries a challenge; the page is only measured, never
// submitted, so any well-formed challenge will do.
const LOGIN_URL = `${KEYCLOAK_URL}/realms/riaride/protocol/openid-connect/auth?${new URLSearchParams(
  {
    client_id: 'riaride-spa',
    redirect_uri: `${APP_URL}/`,
    response_type: 'code',
    scope: 'openid',
    code_challenge: 'A'.repeat(43),
    code_challenge_method: 'S256',
  },
)}`;

interface GuestPage {
  name: string;
  url: string;
  loggedIn: boolean;
}

const PAGES: GuestPage[] = [
  { name: 'Landing page', url: `${APP_URL}/`, loggedIn: false },
  { name: 'Login', url: LOGIN_URL, loggedIn: false },
  // The guest home holds both: the bikes at each hub and the card of the guest's pass.
  { name: 'Find bikes and my pass', url: `${APP_URL}/guest`, loggedIn: true },
  { name: 'Trips', url: `${APP_URL}/guest/trips`, loggedIn: true },
];

interface Result {
  page: GuestPage;
  scores: Record<string, number | null>;
  failures: string[];
}

async function logInAsGuest(context: BrowserContext): Promise<void> {
  const page = await context.newPage();
  await page.goto(`${APP_URL}/`);
  await page.getByRole('button', { name: 'Log in', exact: true }).click();
  await page.getByLabel('Email or username').fill(GUEST);
  await page.getByLabel('Password', { exact: true }).fill(devUserPassword());
  await page.getByRole('button', { name: 'Log in', exact: true }).click();
  await page.getByRole('navigation', { name: 'Main' }).waitFor();
  await page.close();
}

async function measure(context: BrowserContext, page: GuestPage): Promise<Result> {
  // A page opened here only to clear the cache is closed again, so none is left behind.
  const existing = context.pages().at(0);
  const target = existing ?? (await context.newPage());
  const cdp = await context.newCDPSession(target);
  await cdp.send('Network.clearBrowserCache');
  await cdp.detach();
  if (!existing) await target.close();

  // Lighthouse would otherwise clear the origin's storage, cookies included, and log the guest out.
  const run = await lighthouse(page.url, {
    port: PORT,
    output: 'html',
    logLevel: 'error',
    onlyCategories: CATEGORIES,
    disableStorageReset: true,
  });
  if (!run) throw new Error(`Lighthouse returned no result for ${page.name}`);
  if (run.lhr.runtimeError) {
    throw new Error(`${page.name}: ${run.lhr.runtimeError.code} ${run.lhr.runtimeError.message}`);
  }
  // A guest who is not logged in is sent to the landing page on the same origin, so the path is
  // compared too: otherwise the landing page would be measured under the guest page's name.
  const final = new URL(run.lhr.finalDisplayedUrl);
  const expected = new URL(page.url);
  if (page.loggedIn && (final.origin !== expected.origin || final.pathname !== expected.pathname)) {
    throw new Error(
      `${page.name} ended on ${run.lhr.finalDisplayedUrl}: the guest is not logged in`,
    );
  }

  const file = page.name.toLowerCase().replace(/[^a-z]+/g, '-');
  writeFileSync(join(OUT, `${file}.html`), run.report as string);

  const scores: Record<string, number | null> = {};
  for (const id of CATEGORIES) scores[id] = run.lhr.categories[id]?.score ?? null;
  const failures = Object.entries(BUDGETS)
    .filter(([id, minimum]) => (scores[id] ?? 0) < minimum)
    .map(([id, minimum]) => `${id} ${percent(scores[id])} < ${percent(minimum)}`);
  return { page, scores, failures };
}

function percent(score: number | null | undefined): string {
  return score === null || score === undefined ? 'n/a' : String(Math.round(score * 100));
}

function summary(results: Result[]): string {
  const header = `| Page | ${CATEGORIES.join(' | ')} | Budgets |`;
  const rule = `|${' --- |'.repeat(CATEGORIES.length + 2)}`;
  const rows = results.map(
    ({ page, scores, failures }) =>
      `| ${page.name} | ${CATEGORIES.map((id) => percent(scores[id])).join(' | ')} | ${
        failures.length ? `Missed: ${failures.join(', ')}` : 'Met'
      } |`,
  );
  return [
    '## Lighthouse on the guest pages (mobile)',
    '',
    `Budgets: ${Object.entries(BUDGETS)
      .map(([id, minimum]) => `${id} ≥ ${percent(minimum)}`)
      .join(', ')}.`,
    '',
    header,
    rule,
    ...rows,
    '',
  ].join('\n');
}

async function main(): Promise<void> {
  rmSync(OUT, { recursive: true, force: true });
  mkdirSync(OUT, { recursive: true });
  const profile = mkdtempSync(join(tmpdir(), 'riaride-lighthouse-'));
  const context = await chromium.launchPersistentContext(profile, {
    args: [`--remote-debugging-port=${PORT}`],
  });
  const results: Result[] = [];
  try {
    for (const page of PAGES.filter((guestPage) => !guestPage.loggedIn)) {
      results.push(await measure(context, page));
    }
    await logInAsGuest(context);
    for (const page of PAGES.filter((guestPage) => guestPage.loggedIn)) {
      results.push(await measure(context, page));
    }
  } finally {
    await context.close();
    rmSync(profile, { recursive: true, force: true });
  }

  const text = summary(results);
  writeFileSync(join(OUT, 'summary.md'), text);
  console.log(text);
  if (process.env.GITHUB_STEP_SUMMARY) appendFileSync(process.env.GITHUB_STEP_SUMMARY, text);

  const missed = results.filter((result) => result.failures.length > 0);
  for (const { page, failures } of missed) {
    console.error(`::error title=Lighthouse budget::${page.name}: ${failures.join(', ')}`);
  }
  process.exitCode = missed.length > 0 ? 1 : 0;
}

await main();
