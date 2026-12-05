import { defineConfig, devices } from '@playwright/test';

// End-to-end tests drive the web UI against the Compose stack (QA Manual 5.3): run them after
// `docker compose -f infra/compose.yaml --profile app up -d --build`,
// `infra/keycloak/create-dev-users.sh` and `infra/keycloak/backend-client-secret.sh` (README.md). They run outside the regular build: nightly on main, on
// demand and on each iteration tag (.github/workflows/e2e.yml).
const GLOBAL_SETTINGS = ['**/base-prices.spec.ts', '**/usage-rules.spec.ts'];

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
        ['html', { open: 'never' }],
        [
          'junit',
          // Annotations become JUnit properties: "requirements" links a result to its story in Xray.
          { outputFile: 'test-results/junit.xml', embedAnnotationsAsProperties: true },
        ],
      ]
    : [['list'], ['html', { open: 'never' }]],
  use: {
    // Keycloak lets the SPA return only to http://localhost:8081 (infra/README.md).
    baseURL: process.env.E2E_BASE_URL ?? 'http://localhost:8081',
    trace: 'retain-on-failure',
    screenshot: 'only-on-failure',
    locale: 'en-GB',
    timezoneId: 'Europe/Lisbon',
  },
  // Base prices and rules of use are group-wide: their tests run alone, once every other test
  // has finished, so no other test sees a price or a duration they changed for a moment.
  projects: [
    {
      name: 'chromium',
      testIgnore: GLOBAL_SETTINGS,
      use: { ...devices['Desktop Chrome'] },
    },
    {
      name: 'global-settings',
      testMatch: GLOBAL_SETTINGS,
      dependencies: ['chromium'],
      fullyParallel: false,
      use: { ...devices['Desktop Chrome'] },
    },
  ],
});
