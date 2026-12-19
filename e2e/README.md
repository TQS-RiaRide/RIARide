# End-to-end tests

Playwright (TypeScript) drives the web UI in Chromium against the Compose stack, with axe checking accessibility (QA Manual 5.3 and 5.4). These tests cover the UI path of the core use cases; Cucumber covers the business rules. They run outside the regular build: nightly on `main` and `dev`, on demand (the label `e2e` on a pull request, or _Run workflow_ on a branch), and on each iteration tag (`.github/workflows/e2e.yml`). On `main`, the workflow imports the results into Xray (QA Manual 2.3): each test names its story with the annotation `{ type: 'requirements', description: 'RIA-n' }`, which the JUnit report writes as a property.

The tests are black box. They arrange data only through the public API (stays, guests, passes, hubs, bikes, tickets), with names unique to the run, so runs never depend on each other or on the demo data. They also stand in for the bikes they create, over MQTT with the formats in [`contracts/mqtt/`](../contracts/mqtt/) (`support/bikes.ts`): each bike reports its battery and answers the platform's unlock and lock commands, and a silenced bike never confirms an unlock (BR13). So the simulator is not needed. If it runs anyway (the `sim` profile), it leaves these bikes alone: their codes start with `E2E-` (`uniqueBikeCode`), which the local stack's `IGNORED_VEHICLE_PREFIXES` lists.

Each test mirrors a scenario of its story's feature file (`backend/src/test/resources/features/`), with the business rules it covers in the title (`@BR10`), or the story's acceptance criterion in Jira when there is no feature file yet. Scenarios that need a fixed clock stay in Cucumber. A test that fails on a product defect is never changed to pass: the defect is a Jira bug linked to the story.

## Run locally

Node.js 22.22.2 or later in the 22 line, or 24.15.0 or later. From the repository root:

```bash
docker compose -f infra/compose.yaml --profile app up -d --build --wait
infra/keycloak/create-dev-users.sh
infra/keycloak/backend-client-secret.sh          # guest sign-up uses the Keycloak Admin API
docker compose -f infra/compose.yaml --profile app up -d --wait backend
cd e2e
npm ci
npx playwright install chromium
set -a; . ../infra/.env; set +a   # DEV_USER_PASSWORD, the password of the dev users
npm test
```

The tests that buy a pass need a Stripe test mode key: add `STRIPE_SECRET_KEY=sk_test_...` to `infra/.env` before starting the backend (CI reads the repository secret of the same name). Without it they fail with "The payment could not be completed".

Run the suite only against a local or end-to-end stack, never against staging or production: it creates hubs, bikes, guests and tickets and never deletes them.

If another program listens on port 8080 or 8081 on IPv6, `localhost` reaches it instead of the stack, and every call fails: stop it first (`lsof -nP -iTCP:8081 -sTCP:LISTEN`).

The tests open the frontend container at `http://localhost:8081`, the only address besides the dev server that Keycloak lets the SPA return to, and Keycloak at `http://localhost:8180`. `E2E_BASE_URL` and `E2E_KEYCLOAK_URL` override them. `E2E_MQTT_URL` (default `mqtt://localhost:1883`) is the broker the tests publish to. The HTML report of each run is in `playwright-report/<run>/` (`npx playwright show-report playwright-report/core`).

| Command                                   | What it does                                                                                                |
| ----------------------------------------- | ----------------------------------------------------------------------------------------------------------- |
| `npm test`                                | Runs every test: first `npm run test:core`, then `npm run test:global-settings`, even if the first fails    |
| `npx playwright test -g "retired"`        | Runs the tests whose title matches                                                                          |
| `npm run test:global-settings`            | Runs only the tests of group-wide settings (base prices, rules of use), which must not run alongside others |
| `npm run test:contracts`                  | Validates the MQTT payloads published by `support/bikes.ts` against `contracts/mqtt/` with Ajv              |
| `npm run lighthouse`                      | Measures the guest pages with Lighthouse (below)                                                            |
| `npm run typecheck`                       | Type checks the tests                                                                                       |
| `npm run format` / `npm run format:check` | Formats / checks formatting (Prettier)                                                                      |

## Lighthouse

`npm run lighthouse` measures the guest pages with Lighthouse's mobile settings (RIA-1117, QA Manual 5.4): the landing page, the Keycloak login page, the guest home (bikes and the pass) and the trips page, logged in as `guest.demo`. Run it against the same stack as the tests, with `DEV_USER_PASSWORD` set. Each page must score at least 95 for accessibility and 80 for performance (`lighthouse/run.ts`); it exits with an error if one misses a budget. The HTML reports and a summary go to `lighthouse-report/` (not committed). The E2E workflow runs it after the tests; a missed budget does not fail the job.

## Tests

Each spec names its story in the `requirements` annotation; stories that are not merged yet fail until they are.

| File                                     | Story                    | What it covers                                                                                                                                                                 |
| ---------------------------------------- | ------------------------ | ------------------------------------------------------------------------------------------------------------------------------------------------------------------------------ |
| `tests/register-stay.spec.ts`            | RIA-50                   | The hotel manager registers a stay and gets a unique, working stay code; required fields, dates, another hotel, other roles; axe                                               |
| `tests/change-stay.spec.ts`              | RIA-1147                 | Early check-out and cancellation of a stay, confirmed first; the cancelled code no longer signs up; axe                                                                        |
| `tests/guest-sign-up.spec.ts`            | RIA-51                   | Sign-up with an active stay code and on the check-out day; unknown code, email taken, empty and invalid fields, keyboard only; axe                                             |
| `tests/returning-guest.spec.ts`          | RIA-1142                 | A running stay asks for no new code and cannot be replaced; the form an ended stay shows, in both languages; axe                                                               |
| `tests/deposit-refund.spec.ts`           | RIA-114                  | Closed pass deposit refund outcomes in Charges (full refund, partial refund, withheld, failed refund) in English and Portuguese; axe                                           |
| `tests/buy-pass.spec.ts`                 | RIA-52                   | Each pass type, price plus deposit, same price at every hotel, declined card, retry with another card, no second pass; axe                                                     |
| `tests/find-bikes.spec.ts`               | RIA-53, RIA-59           | Only available bikes with at least 20 % battery are offered (90/55/20/19/15), maintenance and retired bikes hidden, a battery drop to 18 %; axe                                |
| `tests/gbfs.spec.ts`                     | RIA-53 (RIA-1116)        | Public GBFS v3.0 discovery, metadata and station feeds respond without authentication and reflect a new hub and docked bike                                                    |
| `tests/start-trip.spec.ts`               | RIA-54, RIA-87           | Unlock from the list or by code, unknown and low-battery codes, one bike at a time, no pass, unlock not confirmed in 30 s, pass activation; axe                                |
| `tests/contention.spec.ts`               | RIA-54                   | Two guests on one bike, double tap, 500 and aborted unlock, failed list refresh, trip in two tabs, lost session                                                                |
| `tests/book-bike.spec.ts`                | RIA-90                   | Book a bike, held for 15 minutes; a trip on the booked bike uses the booking; axe with a bike booked                                                                           |
| `tests/end-trip.spec.ts`                 | RIA-55                   | End at a hub with a free slot, a full hub refused with the nearest free hubs, a hub that fills up before confirming; axe                                                       |
| `tests/view-pass-and-trips.spec.ts`      | RIA-117, RIA-118         | The pass and its end, in both languages; the trips and charges, never another guest's; axe                                                                                     |
| `tests/responsive-guest.spec.ts`         | RIA-51, RIA-52, RIA-53   | Sign-up, log in, the bikes and the pass dialog on a phone viewport, with no sideways scrolling                                                                                 |
| `tests/fleet-dashboard.spec.ts`          | RIA-120 (RIA-56, RIA-57) | Hub occupancy (full, almost empty) and open tickets; register a hub and a bike with their errors; search and low battery filter; axe                                           |
| `tests/fleet-all-bikes.spec.ts`          | RIA-120 (RIA-1139)       | A bike on a trip and a retired bike stay listed at no hub, in both languages, and take no slot; axe                                                                            |
| `tests/change-bike-state.spec.ts`        | RIA-91                   | Retire, deactivate and activate a bike, open a ticket from its actions; axe                                                                                                    |
| `tests/telemetry.spec.ts`                | RIA-58                   | A battery reading sent over MQTT shows on the fleet dashboard within 5 seconds                                                                                                 |
| `tests/open-maintenance-ticket.spec.ts`  | RIA-92                   | An operator opens a ticket; a retired bike and an empty fault are refused; a technician has no form; axe                                                                       |
| `tests/ticket-during-trip.spec.ts`       | RIA-92                   | A ticket for a bike in use: it moves to maintenance only when the trip ends                                                                                                    |
| `tests/assign-ticket.spec.ts`            | RIA-93                   | The operator assigns a ticket and the technician sees it; tickets opened elsewhere are listed; axe                                                                             |
| `tests/close-maintenance-ticket.spec.ts` | RIA-94                   | The technician closes their ticket and the bike is available again; axe                                                                                                        |
| `tests/operator-ticket-list.spec.ts`     | RIA-95                   | The operator's list shows a ticket opened elsewhere, from the platform, without the out-of-SLA mark; axe on the tickets page                                                   |
| `tests/create-suggested-route.spec.ts`   | RIA-115                  | The manager publishes a route a guest can open; name, hotel, stops, repeated stops, another hotel; axe                                                                         |
| `tests/view-suggested-route.spec.ts`     | RIA-116                  | The guest opens a route and sees its hubs and the bikes at the start; axe                                                                                                      |
| `tests/roles.spec.ts`                    | RIA-86                   | Each role sees only its workspaces; other areas, unknown pages and logged-out visitors                                                                                         |
| `tests/manage-account-roles.spec.ts`     | RIA-113                  | The admin gives a role to a user with none, who sees the new menu after logging in again; a deactivated account cannot log in; operator refused; axe                           |
| `tests/log-out.spec.ts`                  | RIA-86                   | Log out and back on the landing page; axe on the log-in page (Keycloak theme) in English and Portuguese                                                                        |
| `tests/switch-language.spec.ts`          | RIA-119                  | A Portuguese browser switched to English on the home page, axe in both languages; the main screens in Portuguese and back in English, no raw translation keys, the choice kept |
| `tests/service-kpis.spec.ts`             | RIA-122, RIA-123         | The four service indicators per hotel and the technical metrics; the public site does not serve the Prometheus metrics; axe                                                    |
| `tests/view-kpis.spec.ts`                | RIA-122                  | A hotel manager sees last month's four indicators for their hotel only                                                                                                         |
| `tests/set-base-pass-prices.spec.ts`     | RIA-121                  | A new price for new purchases at every hotel, bought passes keep theirs, invalid prices; operator refused; axe                                                                 |
| `tests/usage-rules.spec.ts`              | RIA-96                   | The manager sets the maximum trip duration and a hub's capacity in the backoffice                                                                                              |

## Smoke tests

Five tests carry the tag `@smoke` in their title: sign-up, buying a pass, booking, starting a trip and ending it at a hub. `npm run test:smoke` runs only them (`npm run test:cross-browser` runs the same five in Firefox, WebKit and a Pixel 5, in the E2E workflow after the core tests), and `.github/workflows/e2e-smoke.yml` does so on every pull request to `main` (the release of `dev`). Tag a test `@smoke` only for a step of that core flow: the check must stay short.
