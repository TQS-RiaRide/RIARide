import { defineConfig, devices } from '@playwright/test';

// End-to-end tests drive the web UI against the Compose stack (QA Manual 5.3): run them after
// `docker compose -f infra/compose.yaml --profile app up -d --build`,
// `infra/keycloak/create-dev-users.sh` and `infra/keycloak/backend-client-secret.sh`
// (README.md). They run outside the regular build: nightly on main and dev, on demand and on each
// iteration tag (.github/workflows/e2e.yml).
const GLOBAL_SETTINGS = ['**/set-base-pass-prices.spec.ts', '**/usage-rules.spec.ts'];

// `npm test` runs the two projects one after the other, each as its own run (package.json), so
// the JUnit report of each run gets its own file and neither overwrites the other.
const RUN = process.env.E2E_RUN ?? 'all';

export default defineConfig({
  testDir: './tests',
  globalSetup: './support/global-setup.ts',
  fullyParallel: false,
  forbidOnly: !!process.env.CI,
  retries: process.env.CI ? 1 : 0,
  // The whole stack answers each step (Keycloak, backend, PostgreSQL), and a long-lived local stack
  // keeps every run's hubs and bikes, so the default 5 s per assertion is too tight.
  expect: { timeout: 10_000 },
  reporter: process.env.CI
    ? [
        ['list'],
        ['html', { open: 'never', outputFolder: `playwright-report/${RUN}` }],
        [
          'junit',
          // Annotations become JUnit properties: "requirements" links a result to its story in Xray.
          { outputFile: `test-results/junit-${RUN}.xml`, embedAnnotationsAsProperties: true },
        ],
        // JUnit shows a test that passed on its retry as a plain pass; this report keeps the
        // "flaky" status, which .github/workflows/e2e.yml lists on the run's summary.
        ['json', { outputFile: `test-results/results-${RUN}.json` }],
      ]
    : [['list'], ['html', { open: 'never', outputFolder: `playwright-report/${RUN}` }]],
  use: {
    // Keycloak lets the SPA return only to http://localhost:8081 (infra/README.md).
    baseURL: process.env.E2E_BASE_URL ?? 'http://localhost:8081',
    trace: 'retain-on-failure',
    screenshot: 'only-on-failure',
    locale: 'en-GB',
    timezoneId: 'Europe/Lisbon',
  },
  // Base prices and rules of use are group-wide: their tests run alone, after every other test
  // (`npm test`, and two steps in e2e.yml), so no other test sees a price or a duration they
  // changed for a moment. Not a project dependency: Playwright would skip them whenever another
  // test fails, and some fail on purpose until their bug is fixed or their story is merged.
  // Each project keeps its own output folder, so the second run does not delete the first's.
  projects: [
    {
      name: 'chromium',
      testIgnore: GLOBAL_SETTINGS,
      outputDir: 'test-results/chromium',
      use: { ...devices['Desktop Chrome'] },
    },
    // The five @smoke flows in the other engines and on a phone (QA Manual 5.3): Firefox and WebKit
    // render and schedule differently from Chromium. On demand: `npm run test:cross-browser`.
    ...(
      [
        ['firefox', devices['Desktop Firefox']],
        ['webkit', devices['Desktop Safari']],
        ['mobile-chrome', devices['Pixel 5']],
      ] as const
    ).map(([name, device]) => ({
      name,
      grep: /@smoke/,
      testIgnore: GLOBAL_SETTINGS,
      outputDir: `test-results/${name}`,
      use: { ...device },
    })),
    {
      name: 'global-settings',
      testMatch: GLOBAL_SETTINGS,
      outputDir: 'test-results/global-settings',
      fullyParallel: false,
      use: { ...devices['Desktop Chrome'] },
    },
  ],
});
