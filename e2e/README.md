# End-to-end tests

Playwright (TypeScript) drives the web UI in Chromium against the Compose stack, with axe checking accessibility (QA Manual 5.3 and 5.4). These tests cover the UI path of the core use cases; Cucumber covers the business rules. They run outside the regular build: nightly on `main`, on demand (the label `e2e` on a pull request, or _Run workflow_ on a branch), and before each tag (`.github/workflows/e2e.yml`). On `main`, the workflow imports the results into Xray (QA Manual 2.3): each test names its story with the annotation `{ type: 'requirements', description: 'RIA-n' }`, which the JUnit report writes as a property.

Each run creates its own hub and bikes through the public API, with codes unique to the run, so runs never depend on each other or on the demo data.

## Run locally

Node.js 22.22.2 or later in the 22 line, or 24.15.0 or later. From the repository root:

```bash
docker compose -f infra/compose.yaml --profile app up -d --build --wait
infra/keycloak/create-dev-users.sh
cd e2e
npm ci
npx playwright install chromium
set -a; . ../infra/.env; set +a   # DEV_USER_PASSWORD, the password of the dev users
npm test
```

The tests open the frontend container at `http://localhost:8081`, the only address besides the dev server that Keycloak lets the SPA return to, and Keycloak at `http://localhost:8180`. `E2E_BASE_URL` and `E2E_KEYCLOAK_URL` override them. The HTML report is in `playwright-report/` (`npx playwright show-report`).

| Command                                   | What it does                           |
| ----------------------------------------- | -------------------------------------- |
| `npm test`                                | Runs every test                        |
| `npx playwright test -g "retired"`        | Runs the tests whose title matches     |
| `npm run typecheck`                       | Type checks the tests                  |
| `npm run format` / `npm run format:check` | Formats / checks formatting (Prettier) |

## Tests

| File                                     | Story   | What it covers                                                                                                                                                                                                                                          |
| ---------------------------------------- | ------- | ------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| `tests/open-maintenance-ticket.spec.ts`  | RIA-92  | An operator opens a ticket; a retired bike and an empty fault are refused; a technician has no form; axe in English and Portuguese                                                                                                                      |
| `tests/close-maintenance-ticket.spec.ts` | RIA-94  | The technician closes their ticket and the bike is available again; axe on the technician's tickets in English and Portuguese                                                                                                                           |
| `tests/manage-account-roles.spec.ts`     | RIA-113 | The admin gives the technician role in the web UI and the user, who had no role, sees the maintenance menu after logging in again; a deactivated account cannot log in; an operator has no access; axe on the accounts screen in English and Portuguese |
| `tests/view-kpis.spec.ts`                | RIA-122 | A hotel manager sees last month's four indicators for their hotel only; axe on the KPI page in English and Portuguese                                                                                                                                   |
