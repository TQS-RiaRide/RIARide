# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Project status

Group project for the TQS course: a *light-mobility fleet-as-a-service* platform, graded on both the product and the evidence that quality was built in from the start. A practice only counts if the QA Manual's compliance table links to evidence of it working.

The backend (Spring Boot 4.1, Java 21, Spring Modulith, Maven) and frontend (React, Vite, TypeScript) walking skeletons exist. The minimal fleet simulator (Python, MQTT) is in `simulator/`; its message formats are the JSON Schemas in `contracts/mqtt/`.

### Backend commands

Run from `backend/`, with JDK 21 active (`java -version`).

| Task | Command |
|---|---|
| Unit tests (Surefire, `*Test.java` / `*Tests.java`) | `./mvnw test` |
| Integration tests only (Failsafe, `*IT.java`; need Docker for PostgreSQL and Keycloak containers) | `./mvnw verify -DskipUnitTests=true` |
| All tests and JaCoCo report | `./mvnw verify` |
| Format / check formatting (Spotless, Google Java Style; the check also runs in `verify` and CI) | `./mvnw spotless:apply` / `./mvnw spotless:check` |
| Style rules the formatter does not apply (Checkstyle with Google checks, `config/checkstyle/`; also runs in `verify` and CI, main and test code) | `./mvnw checkstyle:check` |
| Single unit test | `./mvnw test -Dtest=ModularityTests` (or `-Dtest=ModularityTests#verifiesModuleStructure`) |
| Single integration test | `./mvnw verify -DskipUnitTests=true -Dit.test=HealthEndpointIT` |
| Rewrite the committed OpenAPI contract (`contracts/openapi/`) after a deliberate API change; `OpenApiContractIT` fails while they differ | `./mvnw verify -DskipUnitTests=true -Dit.test=OpenApiContractIT -Dopenapi.update=true`, then `npm run api:types` in `frontend/` |
| Acceptance tests (Cucumber, Failsafe; needs Docker) | `./mvnw verify -DskipUnitTests=true -Dit.test=CucumberIT` (reports in `target/cucumber-reports/`; `@wip` scenarios are excluded) |
| Run the app | Start `infra/compose.yaml` first (below), then `DB_PASSWORD=<POSTGRES_PASSWORD from infra/.env> ./mvnw spring-boot:run` (health at `http://localhost:8080/actuator/health`; metrics and health details on the management port, `http://localhost:9081/actuator/prometheus`). Without an MQTT broker the backend still starts and retries every 5 s; `MQTT_ENABLED=false` turns the telemetry adapter off |
| Mutation testing (PIT, in CI after the integration tests; fails below 90 % killed; trips, passes and maintenance; report in `target/pit-reports/`) | `./mvnw -Pmutation test-compile org.pitest:pitest-maven:mutationCoverage` |
| Dependency vulnerabilities (OWASP Dependency-Check, fails on CVSS ≥ 7; report in `target/dependency-check-report.html`; the first run downloads the NVD data, faster with `NVD_API_KEY` set) | `./mvnw dependency-check:check` |
| Docker image | `docker build -t riaride-backend .` |

Payments use Stripe test mode behind the `PaymentGateway` port (ADR 0008). The backend reads the secret key from `STRIPE_SECRET_KEY` and fails at startup if the key is missing or is not a test mode key (`sk_test_...`). To run the app without making payments, any `sk_test_` value works. The tests stub Stripe with WireMock and use a dummy key from `src/test/resources/config/application.yml`, so they need no real key or network access.

To skip unit tests use `-DskipUnitTests=true`, not `-DskipTests`: the pom binds Surefire's `skipTests` to `skipUnitTests`, so `-DskipTests` does not skip them.

The backend reads `DB_URL`, `DB_USERNAME`, `DB_PASSWORD` and `KEYCLOAK_ISSUER_URI`, and for vehicle telemetry `MQTT_ENABLED`, `MQTT_URL` (default `tcp://localhost:1883`), `MQTT_CLIENT_ID`, `MQTT_USERNAME` and `MQTT_PASSWORD`, `API_DOCS_ENABLED` (default `true`; `false` turns off the public OpenAPI document and Swagger UI), `GBFS_PUBLIC_URL` (the public address the links in the GBFS feed's `gbfs.json` name, set by both Compose files; empty uses the request's address), and `MANAGEMENT_PORT` (default `9081`, Actuator's own port, never published by Compose); the defaults point at the local stack. The MQTT session is kept per client id, so run one backend instance per `MQTT_CLIENT_ID`. Integration tests never use these: they start their own containers, and turn MQTT off unless they start Mosquitto.

### Local stack (PostgreSQL, Keycloak and Mosquitto)

Run from the repository root; details in [`infra/README.md`](infra/README.md).

| Task | Command |
|---|---|
| First time | `cp infra/.env.example infra/.env`, then set every password |
| Start | `docker compose -f infra/compose.yaml up -d` |
| Start the whole platform in containers (backend, frontend, simulator) | `docker compose -f infra/compose.yaml --profile app --profile sim up -d --build` |
| Start Prometheus, Grafana, Loki and Alloy (technical metrics and deployment dashboards, logs) | `docker compose -f infra/compose.yaml --profile monitoring up -d`, with the `app` profile for the backend's logs ([`infra/README.md`](infra/README.md), "Monitoring") |
| Test the Grafana alert rules on the SLOs (promtool unit tests, and that Grafana loads the rules with their queries and keeps the email settings out of its log; need Docker and jq, and the second also curl; also in the `Infra lint` workflow) | `infra/monitoring/alerting-tests/run.sh` and `infra/monitoring/alerting-tests/check-grafana-provisioning.sh` |
| Create synthetic users (idempotent) | `infra/keycloak/create-dev-users.sh` |
| Reset (re-imports the realm) | `docker compose -f infra/compose.yaml down -v` |

The Keycloak realm is `infra/keycloak/riaride-realm.json`; the Cucumber tests import the same file. Hotel managers carry the hotel they manage in the `hotel_id` token claim.

### Deployment (staging and production on the university VM)

Details in [`infra/deploy/README.md`](infra/deploy/README.md). When CI passes on `main`, `.github/workflows/publish.yml` builds, scans (Trivy) and pushes images to GHCR, then deploys them to staging through `deploy.yml` on a self-hosted runner on the VM. An iteration tag runs `release.yml`, which tags the same images and deploys them to production after approval. Secrets are GitHub environment secrets (`staging`, `production`), never files on the VM. Both environments load the demo data and create the demo users, once, with one password secret per role (`DEMO_*_PASSWORD`; production creates staff accounts only when theirs is set). Staging's deploy also brings up the one monitoring stack for both environments (its own project, `riaride-monitoring`), with Grafana at staging's `<PUBLIC_URL>/grafana/`, and emails the SLO alerts through the secrets `SMTP_HOST`, `SMTP_USER`, `SMTP_PASSWORD`, `SMTP_FROM` and `ALERT_EMAIL_TO`, which its deploys require.

| Task | Command |
|---|---|
| One-time VM setup (over SSH, eduroam or VPN) | `sudo infra/deploy/bootstrap-vm.sh <vm-hostname>` |
| Redeploy or roll back | Run the `Deploy` workflow (environment, image tag `sha-<commit>`, `iter<n>`, `final_v<n>` or `v<major>.<minor>.<patch>`) |
| Logs or take a stack down | Run the `Logs` or `Clean` workflow |
| Lint the workflows and deploy scripts (the `Infra lint` workflow also checks the Dockerfiles with hadolint, that both Compose stacks resolve, the Prometheus config and Grafana dashboards, and the SLO alert rules, on every change to them; it is not part of `CI result`) | `actionlint` and `shellcheck -x infra/deploy/*.sh infra/keycloak/*.sh infra/monitoring/alerting-tests/*.sh` |

### Frontend commands

Run from `frontend/`, with Node.js 22.22.2 or later in the 22 line, or 24.15.0 or later (24 LTS recommended). Details in [`frontend/README.md`](frontend/README.md).

| Task | Command |
|---|---|
| Install dependencies | `npm ci` |
| Dev server (`/api/v1` forwarded to `http://localhost:8080`; `VITE_BACKEND_URL` overrides it) | `npm run dev` (at `http://localhost:5173`) |
| Dev server with sample data and synthetic roles, no backend or Keycloak | `npm run dev:demo` |
| Lint (typescript-eslint strict, react-hooks) | `npm run lint` |
| Format / check formatting (Prettier) | `npm run format` / `npm run format:check` |
| Unit tests (Vitest, React Testing Library) | `npm test` |
| Tests with LCOV coverage (`coverage/`, read by SonarQube) | `npm run test:coverage` |
| Single test file or test | `npx vitest run src/features/health/api.test.ts -t "unreachable"` |
| Type check and production build (`dist/`) | `npm run build` |
| Regenerate the API types after the OpenAPI contract changes / check them (CI) | `npm run api:types` / `npm run api:types:check` |
| Dependency vulnerabilities (fails on high or critical) | `npm audit --audit-level=high` |
| Keycloak login theme jar (`dist_keycloak/`; the app's components on Keycloak's pages; needs Maven and a JDK) | `npm run build:keycloak-theme` |
| Docker image | `docker build -t riaride-frontend .` |

### End-to-end tests

Run from `e2e/` against the Compose stack started with the `app` profile, after `infra/keycloak/create-dev-users.sh` and `infra/keycloak/backend-client-secret.sh` (then restart the backend), with `DEV_USER_PASSWORD` from `infra/.env` in the environment. The tests that buy a pass need `STRIPE_SECRET_KEY=sk_test_...` in `infra/.env`; the tests answer for their bikes over MQTT, so the simulator is not needed. Details in [`e2e/README.md`](e2e/README.md).

| Task | Command |
|---|---|
| Install | `npm ci` then `npx playwright install chromium` |
| Run (Playwright and axe) | `npm test` |
| Smoke (5 tests tagged `@smoke`: sign-up, buy a pass, book, start, end; runs in CI on every pull request to `main`) | `npm run test:smoke` |
| The same 5 smoke tests in Firefox, WebKit and a Pixel 5 (needs `npx playwright install firefox webkit`; runs in the E2E workflow after the core tests) | `npm run test:cross-browser` |
| On demand in CI | Add the label `e2e` to the pull request, or `gh workflow run e2e.yml --ref <branch>` once the workflow is on `main`; it also runs on each iteration tag. It reads the repository secret `STRIPE_SECRET_KEY` (test mode) |

### Load tests

Run from the repository root with Docker, against a running backend (`BASE_URL`, default `http://localhost:8080`). Details and the comparison with the technical metrics in [`load/README.md`](load/README.md). `load/book-and-start.js` is the SLO1/SLO2 test of book, start and end (scenarios `smoke`, `load`, `peak`); it needs the stack with the `app` and `sim` profiles and the loadtest data (`infra/loadtest/`), and `LOADTEST_GUEST_PASSWORD` (any value locally) in the environment. `load/api-metrics.js` loads the public `pass-prices` endpoint.

| Task | Command |
|---|---|
| Seed / remove the loadtest data on the local stack (seed again before each run) | `infra/loadtest/loadtest-data-local.sh seed` / `infra/loadtest/loadtest-data-local.sh remove` |
| k6 book-and-start, `smoke` (1 VU, 1 min), `load` (50 VUs, 10 min) or `peak` (15 → 50 → 15 VUs, 9 min) | `docker run --rm --user "$(id -u):$(id -g)" --network host -e SCENARIO=smoke -e LOADTEST_GUEST_PASSWORD -v "$PWD/load:/load:ro" -v "$PWD/load/results:/load/results" grafana/k6@sha256:3d8e5c7f1d53ec59408c2ffbd9943602a0985ffcbd4a2430ec00f3ffca89796e run --summary-export /load/results/smoke-summary.json /load/book-and-start.js` |
| Unit tests of the k6 helpers (Node 24, no dependencies; also in CI) | `cd load && npm test` |
| Against staging (seed, smoke, the chosen scenario and cleanup; results as an artifact) | `gh workflow run load.yml -f scenario=load -f generator=github-hosted` (once on `main`; needs the `LOADTEST_GUEST_PASSWORD` secret of `staging`) |
| k6 at 50 virtual users on `pass-prices` (summary in `load/results/`, git-ignored) | `docker run --rm --user "$(id -u):$(id -g)" --network host -e BASE_URL=http://localhost:8080 -v "$PWD/load:/load:ro" -v "$PWD/load/results:/load/results" grafana/k6@sha256:3d8e5c7f1d53ec59408c2ffbd9943602a0985ffcbd4a2430ec00f3ffca89796e run --summary-export /load/results/api-metrics-summary.json /load/api-metrics.js` |

### Simulator commands

Run from `simulator/`, with Python 3.12 or later, after `pip install -r requirements-dev.txt` in a virtual environment. Details in [`simulator/README.md`](simulator/README.md).

| Task | Command |
|---|---|
| Lint / check formatting (ruff) | `ruff check .` / `ruff format --check .` (`ruff format .` fixes) |
| Unit and contract tests | `python -m pytest` |
| Integration tests against Mosquitto in Testcontainers (needs Docker) | `python -m pytest -m integration` |
| Both, with coverage (`coverage.xml`, read by SonarQube) | `python -m pytest --cov --cov-report=` then `python -m pytest -m integration --cov --cov-append --cov-report=term --cov-report=xml` |
| Single test | `python -m pytest tests/test_simulator.py -k unlock` |
| Dependency vulnerabilities | `pip-audit -r requirements.txt` |
| Regenerate the hashed requirements after changing a `.in` file | `pip-compile --generate-hashes --allow-unsafe -o requirements.txt requirements.in` (and the same for `requirements-dev`) |
| Run with a local Mosquitto (from the repository root) | `docker compose -f simulator/compose.yaml up --build` |
| Docker image | `docker build -t riaride-simulator .` |

### AI review findings

The script in `tools/ai-review-findings/` (Python 3.12 or later, standard library and the GitHub CLI) counts the findings recorded in pull request bodies by severity and decision (QA Manual 6.7). Each row of a PR's *AI review findings* table starts with the severity, for example `| HIGH: ... | Accepted | reason |`. Details in [`docs/ai-review.md`](docs/ai-review.md).

| Task | Command |
|---|---|
| Count findings (from the repository root, `gh` logged in) | `python tools/ai-review-findings/ai_review_findings.py --state merged --base dev` (`--format csv` or `json` for the analysis) |
| Lint and tests (from `tools/ai-review-findings/`, after `pip install -r requirements-dev.txt`) | `ruff check . && ruff format --check . && python -m pytest --cov` |

### Xray import

`tools/xray-import/` (Python 3.12 or later, standard library) sends the CI reports to Xray Cloud for the `Xray import` and `E2E` workflows. It sends each report at most once and labels its Test Execution `ci-run-<CI run id>-<kind>`; on an unclear answer (Xray's gateway answers 504 at about three minutes while the import still finishes) it waits for that label instead of sending again, so re-running an import never creates a duplicate. Details in [`tools/xray-import/README.md`](tools/xray-import/README.md).

| Task | Command |
|---|---|
| Import a past CI run of `dev` or `main` again | `gh workflow run xray-import.yml -f run_id=<CI run id>` |
| Lint and tests (from `tools/xray-import/`, after `pip install -r requirements-dev.txt`) | `ruff check . && ruff format --check . && python -m pytest --cov` |

All repository content is written in English: code, documentation, reports, pull requests and commits.

Product definitions and backlog:

- Idea and business rules: [team Google Doc](https://docs.google.com/document/d/1w1e6eqr99A0CTGNzh3KBUNgs5tphVJQwKrlbpchY1xo/edit) (in Portuguese)
- Backlog: [Jira, project `RIA`](https://riaride.atlassian.net/jira/software/projects/RIA/boards/1)
- QA practices: [QA Manual](docs/reports/qa-manual/qa-manual.md). Its definition of done, contributor guidelines and review checklist are binding; keep this file consistent with it.

## Domain

- **City:** Vila Ria (fictional). All company, institution and city names must be fictional.
- **Institutional client:** Grupo Hoteleiro Marés, a hotel group with the hotels Marés Centro, Marés Praia and Marés Salinas.
- **Operator:** RodaLeve Fleet Services (e-bikes, maintenance, redistribution, batteries).
- **Flow:** at check-in, the hotel registers the stay and the system generates a stay code. The guest creates an account with an email, a password and that code, buys a pass and makes trips between hubs (hotels and tourist spots), picking up and returning at any hub in the network. The group publishes suggested routes that start and end at a hotel.
- **Roles:** guest, operator (including technician), hotel manager, admin.
- **UI languages:** Portuguese and English.

### Business rules (draft)

| ID | Rule | Proposal |
|---|---|---|
| BR1 | Access | Only guests with an active stay can register and book |
| BR2 | Pass types | 1-day pass (24 h after activation), 3-day pass (72 h) and stay pass (valid until check-out); no pass lasts past the end of the check-out day in Vila Ria |
| BR3 | Pricing | One base price, used by all hotels in the group |
| BR4 | Activation | On the first trip, not at purchase |
| BR5 | Deposit | Charged at purchase, refunded at the end of the pass if there are no problems |
| BR6 | One bike at a time | Each pass can only have one vehicle in use |
| BR7 | Maximum trip duration | 3 h; beyond that, overtime is charged per 15 min |
| BR8 | Pass expires during a trip | The trip continues; time after expiry is charged as overtime |
| BR9 | Check-out | The stay pass ends at check-out; if the bike was not returned, the extra time is overtime |
| BR10 | End of trip | Only at a hub with a free slot; capacity is defined by the client |
| BR11 | Booking | Can be made in advance; the bike is held for 15 min |
| BR12 | Battery | A vehicle below 20 % cannot be booked, nor started from a booking (value comes from telemetry) |
| BR13 | Unlock timeout | A trip whose unlock is not confirmed by telemetry within 30 s fails; the pass stays inactive and the bike stays reserved until the booking expires (BR11) |
| BR14 | Vehicle types *(draft, pending PO approval)* | Each hotel defines which vehicle types (e-bike, e-scooter) its guests may book and ride; at least one type must be allowed |

Gherkin scenarios tag the rules they cover with these IDs (`@BR10`); hub capacity is part of BR10.

Payments are always made by the guest. Invoicing the hotel is out of scope.

Open business questions are listed in section 13 of the [architecture proposal](docs/architecture/README.md).

### Required MVP

- **Guest:** find vehicles by hub and type, book or start immediately, end at a hub; dashboard with the pass, active and past trips, and charges.
- **Operator:** register vehicles and hubs; vehicle lifecycle (`available`, `reserved`, `in use`, `maintenance`, `retired`), including activating and deactivating; maintenance tickets with an SLA deadline assigned to technicians; fleet and ticket dashboard.
- **Hotel backoffice:** rules of use, hub capacity, business KPIs (utilization, availability against the SLA, trips per day, time to repair) and technical metrics (API latency, error rate, telemetry lag).
- **Payments:** deposit and overtime in a sandbox (for example, Stripe test mode) or a simulated gateway.
- **Out of scope:** B2B invoicing, real hardware, native apps, hub telemetry, real payments.

## Architecture: constraints from the assignment

The architecture proposal is I1 work. Already fixed:

- **Backend:** Spring Boot (stable) and Java 21. The machine's default JDK may differ, so confirm 21 is in use.
- **Frontend:** a responsive web UI is required.
- **Simulator:** a separate service, in its own container, emitting battery, position or hub, lock state and fault events per vehicle. The platform reads it only through **one** integration interface (for example, MQTT), behind an adapter. Switching simulators must only require replacing the adapter, with no change to business logic.
- **Payments:** also behind an adapter, covered by integration tests.
- **Infrastructure as code:** production environment described in, for example, Docker Compose. `main` deploys automatically, with representative data, to an environment reachable by the teaching staff.

### Proposed decisions

Pending team review. Full rationale, diagrams and ADRs are in [`docs/architecture/`](docs/architecture/README.md).

- **Backend:** modular monolith with Spring Modulith, built with Maven. Ports and adapters only at external integrations.
- **Database:** PostgreSQL only, with Flyway. Migrations are named `V<n>__<module>_<change>.sql`; a merged migration is never edited; the pull request that merges second renumbers its migrations above the highest on `dev` (architecture, section 6).
- **Frontend:** React, Vite and TypeScript.
- **Simulator:** Python, bidirectional MQTT through Mosquitto.
- **Payments:** Stripe test mode.
- **Authentication:** Keycloak OIDC; guest registration goes through the backend and the Keycloak Admin API.
- **Deployment:** Docker Compose on a university VM, with images in GHCR. VM availability is still to be confirmed.

## Working rules

### Git and Jira

- One feature branch per story, created from `dev` and merged into `dev`; merges only through a pull request approved by another member. `main` is the release branch: `dev` is merged into it by a pull request at the end of each iteration, before the tag. Nobody pushes directly to `dev` or `main`.
- The Jira key (for example, `RIA-12`) must appear in the branch name, the commits and the pull request.
- Branch names: `<type>/RIA-<n>-<short-description>`, for example `feat/RIA-31-book-vehicle`. The `PR rules` check (`.github/workflows/pr-rules.yml`) enforces the branch name and the Jira key in the pull request title, and is a required check on `dev` and `main`; Dependabot and the `dev` → `main` release pull request are exempt.
- Commits: Conventional Commits with the key, for example `feat: RIA-31 add booking endpoint`. Types: `feat`, `fix`, `refactor`, `test`, `docs`, `chore`, `ci`, `perf`.
- Merge with a merge commit, never squash, so test-first (TDD) commits stay in the history of `dev` and `main`. For TDD components, commit the failing test before the implementation.
- Tags at the end of each iteration: `iter1`, `iter2`, ..., `final_v1`, or semver release tags `v<major>.<minor>.<patch>`. At the final tag, the PDF of each report goes in `docs/` (`qa-manual-final.pdf` and `product-specification-final.pdf`); the earlier iterations' PDFs stay in the history at their tags.

### Expected tests

| Type        | Rule                                                                                                                                                                  |
|-------------|-----------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| BDD         | Acceptance criteria of core stories in Gherkin, written at grooming and approved by the Product Owner; Cucumber JVM with REST Assured against the API                |
| Unit        | All business logic, with boundary values; JUnit 5, Mockito, AssertJ / Vitest, React Testing Library / pytest. Business rules are developed test first (TDD)            |
| Integration | `*IT.java`, run by Failsafe separately from Surefire unit tests. Testcontainers for PostgreSQL and Mosquitto; WireMock for payments; never an in-memory database         |
| Contract    | MQTT message formats are JSON Schemas in the repo, validated by the simulator's tests and the backend adapter's tests; the OpenAPI document is committed in `contracts/openapi/`, checked by `OpenApiContractIT`, and the frontend's API types are generated from it |
| E2E         | Playwright (TypeScript) with axe accessibility checks, against the Compose stack; nightly on `main`, on demand and on each iteration tag, **not** on every build      |
| Load        | k6 on book-and-start: p95 < 500 ms and errors < 1 % at 50 virtual users; stress and soak before the final tag                                                         |
| Pairwise    | PICT models in the repo feed JUnit parameterized tests where inputs interact                                                                                          |
| Exploratory | From I3, one 60-minute session per member per iteration, guided by a written charter (one keyboard-only guest flow); process and charters in `docs/exploratory-testing/`|

Tests are linked to stories in Xray (scenario tag `@RIA-n`, JUnit `@Requirement("RIA-n")`, Vitest `requirement('RIA-n')`), and CI imports the results of every push to `dev` and `main` there, into the Test Plan named by the organization variable `XRAY_TEST_PLAN_KEY` (update it when an iteration starts). Imports of `main` also set the fix version named by the variable `XRAY_FIX_VERSION`, if set (the version must exist in Jira; update it before each release). Link tests to stories only: Xray rejects the whole report if a key names a task or epic.

### Quality and CI

- CI on every push and pull request: build, unit and integration tests, quality gate, with a status badge and author notification on failure.
- SonarQube Cloud with JaCoCo, Vitest LCOV and pytest-cov ([dashboard](https://sonarcloud.io/project/overview?id=TQS-RiaRide_RIARide)). Coverage exclusions are by path only, and a file with logic is always measured. They are listed in `sonar-project.properties`, mirrored in the JaCoCo, Vitest and coverage.py configs (QA Manual 3.3). Quality gate on new code: coverage ≥ 80 %, duplication ≤ 3 %, A ratings, 100 % hotspots reviewed. It is part of the required `CI result` check and blocks the merge; Dependabot and fork pull requests get no secrets, so their analysis is skipped and the gate runs on the next push to `main`.
- Dependency vulnerability scanning (QA Manual 3.4): Dependabot opens weekly update pull requests to `dev`; `npm audit --audit-level=high` and `pip-audit` run on every build; OWASP Dependency-Check (fails on CVSS ≥ 7) runs on every pull request and every push to `dev` and `main`. Trivy scans images before they are pushed.
- Never weaken or delete a test, or lower a threshold, to make a build pass.

### Code style

Full guidelines and review checklist: QA Manual, section 3.1 and 3.2.

- **Java:** Google Java Style, enforced by Spotless (google-java-format) and Checkstyle (Google checks; every public type and method in `src/main` has Javadoc; exceptions in `backend/config/checkstyle/`). Package by Spring Modulith module, not by layer; constructor injection only; business rules in the domain, not in controllers; errors as RFC 9457 problem details.
- **TypeScript/React:** `strict` mode, typescript-eslint strict and react-hooks rules, Prettier. Organize by feature; UI text only through the translation files in `frontend/src/locales/<language>/<namespace>.json`, one namespace per feature (`frontend/src/i18n/README.md`).
- **Python:** ruff for lint and format; type hints on public functions.
- **Tests:** arrange, act, assert; names state the behaviour (`shouldRejectBookingWhenBatteryBelow20Percent`); fixed clocks for time rules, no sleeps; Gherkin scenarios tagged with the story key and business rule (`@RIA-31 @BR1`).

### Definition of done

A story is done when: acceptance criteria met (Gherkin + Cucumber for core stories); unit tests for new business logic; integration tests for what it touches (API, persistence with Testcontainers, simulator or payment adapter); a Playwright E2E test if a core UI flow changes; CI green (build, tests, quality gate, no unresolved HIGH/CRITICAL dependency finding); approved by another member with the AI findings table filled in; tests linked in Xray; affected docs updated (API docs, this file, QA Manual); deployed from `main` (from I4); accepted by the Product Owner.

### AI rules

- **Agents never merge.** A human approves every pull request, and any member may have to explain any merged code.
- Do not give AI services secrets, credentials or personal data. Use synthetic data only.
- AI review on pull requests, recording accepted and rejected findings (see `.github/pull_request_template.md`).
- At least two stories must be agent-generated from Gherkin or an OpenSpec proposal and delivered as pull requests.
- Every pull request has exactly one label: `ai:none`, `ai:assisted` or `ai:generated`. The `AI label` check (`.github/workflows/ai-label.yml`) fails a pull request with none, more than one, or an unknown `ai:*` label. It is a required check in the branch protection of `dev` and `main`. Dependabot pull requests get `ai:none` automatically.
- Agent-generated stories follow test author → implementer → reviewer, with a human checkpoint after each step; the implementer must not edit the tests written in the first step. The three agents are defined in `.claude/agents/` (`test-author`, `implementer`, `reviewer`). Commit each agent step with the trailer `Agent: test-author` or `Agent: implementer`; the `Agent boundaries` check fails an `ai:generated` pull request whose implementer commits touch `backend/src/test/` or whose test-author commits touch `backend/src/main/`.
- Jira (Atlassian MCP): read the story, acceptance criteria and Xray Tests before writing code or tests; you may comment with the PR link and move a story to *In progress* or *In review*. Never move a story to *Done*, create, split or estimate stories, or edit Gherkin in Jira (QA Manual 6.4).
- SonarQube (MCP and `sonar-*` skills): read the quality gate, new issues, coverage gaps and duplications, and fix issues in code. Never mark a hotspot as reviewed, accept or close an issue, or change the quality gate, quality profile or coverage exclusions (QA Manual 6.4).
- These instructions must stay consistent with the QA Manual (style, definition of done, test rules, build commands).

### Reports

Product Specification report (draft after I1) and QA Manual (draft in I2). Sources are Markdown in `docs/reports/` (`product-specification/`, `qa-manual/`); the PDF is exported from the final text at the final tag.

## Schedule

| Iteration    | Start (P1/P2; P3/P4 +3 days)   | Focus                                                                                                                                  |
|--------------|--------------------------------|----------------------------------------------------------------------------------------------------------------------------------------|
| I1           | 10 Nov                         | Personas, stories, architecture, walking skeleton with CI, specification draft, SQA tools                                              |
| I2           | 17 Nov                         | First core stories (one generated from a specification), minimal simulator integrated, blocking quality gate, Xray, SLOs, QA Manual v1 |
| I3           | 24 Nov                         | CD, complete API, persistence, integration tests                                                                                       |
| I4           | 1 Dec                          | MVP with representative data, k6, E2E, valued practices                                                                                |
| I5           | 8 Dec                          | Stabilize, reports and critical AI analysis, final tag                                                                                 |
| Presentation | 15 Dec (P1/P2), 18 Dec (P3/P4) | Demo of the deployed MVP and defense of the team's choices                                                                             |
