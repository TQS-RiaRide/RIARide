# RiaRide: quality manual

Maria Mané (125102), Inês Lourenço (125895), Martim Gil (124833), Tomás Xavier (125438)  
v2026-12-12

> Version 3 (iteration I4, RIA-131); version 2 was released with I3 (RIA-112) and version 1 with I2 (RIA-70). This manual tells a new team member which QA practices the team follows and why, and links each one to its evidence. The practices are decided from the start; the evidence links are added as each practice starts working.

## 1. Practices compliance analysis

Status values:

- **Done:** in place, with a link to evidence of it working.
- **Partial:** partly in place, with evidence of what exists.
- **Decided (I*n*):** the policy is defined in this manual; the evidence is due in iteration I*n*.
- **Not adopted:** a valued practice the team chose not to adopt.

A practice counts only when its evidence link shows it working. Expected (E) practices come first. Valued (V) practices are planned in priority order: AI6, needed by the first generated story (AI4), and Q6, T6, T8 and D6, as they reuse tools the expected practices already need, first; T7, T10 and AI7 next; T9 and D5 only if time allows. A V practice that is not working by I5 is marked *Not adopted*, with the reason.

| ID | Practice | Level | Status | Evidence / notes |
|---|---|---|---|---|
| PM1 | Scrum-like management in Jira | E | Partial | [Board](https://riaride.atlassian.net/jira/software/projects/RIA/boards/1) with product backlog and sprints I1 to I4 closed and I5 running; section 2.2 |
| PM2 | User stories with points and acceptance criteria | E | Done | Section 2.2. Every story in the [backlog](https://riaride.atlassian.net/jira/software/projects/RIA/boards/1) has story points and acceptance criteria, checked on 10 December in the Jira hygiene pass ([RIA-1122](https://riaride.atlassian.net/browse/RIA-1122)) |
| PM3 | Jira linked to Git | E | Partial | Keys in branches, commits and PRs: [PR #1](https://github.com/TQS-RiaRide/RIARide/pull/1), [PR #2](https://github.com/TQS-RiaRide/RIARide/pull/2). The development panel needs the GitHub for Jira app. Early commits pushed straight to `main` before protection carry no key |
| PM4 | Burndown and velocity | E | Partial | Section 2.2. Velocity of I2 to I4 from Jira, in section 2.2 and in the board's [velocity](https://riaride.atlassian.net/jira/software/projects/RIA/boards/1/reports/velocity) and [burndown](https://riaride.atlassian.net/jira/software/projects/RIA/boards/1/reports/burndown-chart) reports |
| PM5 | Requirements coverage in Xray | E | Partial | Section 2.3. [Xray import workflow](https://github.com/TQS-RiaRide/RIARide/blob/main/.github/workflows/xray-import.yml) runs after the CI run of every push to `dev` and `main`; its [first run](https://github.com/TQS-RiaRide/RIARide/actions/runs/44077318930) imported the JUnit reports as Test Execution [RIA-169](https://riaride.atlassian.net/browse/RIA-169). Test Plan [RIA-146](https://riaride.atlassian.net/browse/RIA-146) holds one Test per I2 story (RIA-147 to RIA-156, linked to RIA-50 to RIA-59), for each story's main scenario (section 2.3); the Cucumber scenarios run in CI since RIA-68. The [import of the I2 release](https://github.com/TQS-RiaRide/RIARide/actions/runs/45394068765) failed: Xray rejected the JUnit report because some tests named a task (RIA-62) as their requirement, and the simulator and Cucumber imports were skipped. That import stays failed: its reports name RIA-62, so importing them again would fail too. RIA-105 links tests to stories only, keeps the imports independent, adds the frontend results and a manual re-import; it applies from the I3 release. The [import of the I3 release](https://github.com/TQS-RiaRide/RIARide/actions/runs/47356581909) failed for the same reason: Xray rejected the backend JUnit report because tests named the tasks RIA-107 and RIA-101 as their requirement. RIA-111 links those tests to the stories they verify (RIA-53, RIA-117 and RIA-118) or to none, and section 2.3 now has the check that finds such keys before a merge; the evidence exported from Xray on 21 December is, for I4 ([RIA-1104](https://riaride.atlassian.net/browse/RIA-1104)), the [Traceability and Test Coverage summary](evidence/traceability-iter4.pdf), its [full CSV](evidence/traceability-iter4.csv.gz) and [coverage chart](evidence/test-coverage-iter4.png): 40 of 47 stories OK, one NOK and six uncovered; and for I5 ([RIA-1105](https://riaride.atlassian.net/browse/RIA-1105)), the [summary](evidence/traceability-iter5.pdf), [CSV](evidence/traceability-iter5.csv.gz) and [chart](evidence/test-coverage-iter5.png): 46 of 47 OK, and [RIA-1684](https://riaride.atlassian.net/browse/RIA-1684) uncovered, with no linked test. The defects RIA-1090 to RIA-1099 are linked to the runs of the Playwright tests that found them ([RIA-3440](https://riaride.atlassian.net/browse/RIA-3440)), and three exploratory sessions are recorded as Test Executions with their defects ([RIA-4197](https://riaride.atlassian.net/browse/RIA-4197), [RIA-4198](https://riaride.atlassian.net/browse/RIA-4198) and [RIA-4199](https://riaride.atlassian.net/browse/RIA-4199)). Test Plan [RIA-176](https://riaride.atlassian.net/browse/RIA-176) is the I3 plan; its first Test is [RIA-177](https://riaride.atlassian.net/browse/RIA-177) (RIA-92) |
| T1 | BDD: Gherkin scenarios automated with Cucumber | E | Done | Section 5.3. [Feature files](https://github.com/TQS-RiaRide/RIARide/tree/dev/backend/src/test/resources/features) for the I2 to I4 stories, run by `CucumberIT` in the integration tests of every CI run since [PR #22](https://github.com/TQS-RiaRide/RIARide/pull/22); at the end of I4 (9 December), `@wip` was left on the RIA-123 feature (technical metrics, no step definitions yet), on one RIA-58 scenario (a reading updates the bike in less than 5 seconds), on one RIA-93 scenario (a ticket no longer open) and on one RIA-114 scenario (a deposit kept for damage, which needs damage attributed to a trip); on 12 December only the RIA-114 scenario is left |
| T2 | Unit tests for business logic | E | Done | Section 5.2. The backend unit tests (Surefire), Vitest and pytest run in the [CI pipeline](https://github.com/TQS-RiaRide/RIARide/actions/workflows/ci.yml) on every push; JaCoCo, Vitest and pytest-cov coverage is imported into SonarQube |
| T3 | Integration tests, run separately | E | Done | Section 5.2. `*IT` classes run by Failsafe in their own CI step, with PostgreSQL, Keycloak and Mosquitto in Testcontainers and Stripe stubbed by WireMock; every repository, the Flyway migrations, unusable telemetry and a whole trip over the broker are covered ([PR #88](https://github.com/TQS-RiaRide/RIARide/pull/88)); the simulator runs its broker tests separately with `pytest -m integration` ([PR #37](https://github.com/TQS-RiaRide/RIARide/pull/37)) |
| T4 | End-to-end tests of the web UI | E | Done | Section 5.3. Playwright suite in [`e2e/`](../../../e2e/README.md), one spec per story (RIA-125): register a stay, sign up with a stay code, buy a pass, find bikes, start and end a trip, the pass and the trips, the fleet dashboard, bike states, tickets (open, assign, close), suggested routes, roles, languages, the KPIs and base prices, and the guest flow on a phone. The tests stand in for the bikes over MQTT, so unlocks and batteries are part of the arrange step. Run by [`e2e.yml`](../../../.github/workflows/e2e.yml) nightly on `main` and `dev`, on demand and on each iteration tag. Evidence: the [on-demand run of 9 December](https://github.com/TQS-RiaRide/RIARide/actions/runs/48329833593) and the [run of PR #175](https://github.com/TQS-RiaRide/RIARide/actions/runs/48621989451) (RIA-129) passed. The nightly run on `main` fails until the I4 release reaches `main`, since `main` still holds the I3 release |
| T5 | SLOs checked by a k6 load test | E | Partial | Section 5.4; SLOs in Product Specification section 4.2. [`load/book-and-start.js`](../../../load/book-and-start.js) tests book-and-start with smoke, load and peak scenarios whose thresholds are SLO1 and SLO2, run against staging by the [`Load`](../../../.github/workflows/load.yml) workflow; no staging run is recorded yet. [k6 run against the technical metrics](../../../load/results/RIA-123-metrics-match.md) (RIA-123) on `pass-prices` |
| T6 | Test-driven development | V | Done | Section 5.1. Failing tests committed before the implementation and kept visible by merge commits, for example [PR #36](https://github.com/TQS-RiaRide/RIARide/pull/36) (RIA-52), [PR #48](https://github.com/TQS-RiaRide/RIARide/pull/48) (RIA-57) and [PR #37](https://github.com/TQS-RiaRide/RIARide/pull/37) (RIA-60) |
| T7 | Pairwise testing | V | Done | Section 5.5. PICT [model](https://github.com/TQS-RiaRide/RIARide/blob/dev/backend/src/test/resources/pict/overtime.pict), [generated cases](https://github.com/TQS-RiaRide/RIARide/blob/dev/backend/src/test/resources/pict/overtime-cases.csv) and [`OvertimePairwiseTest`](https://github.com/TQS-RiaRide/RIARide/blob/dev/backend/src/test/java/com/riaride/trips/internal/domain/OvertimePairwiseTest.java) (RIA-128), run by Surefire in the CI pipeline |
| T8 | Automated accessibility checks | V | Partial | Sections 3.4 and 5.4. Every Playwright spec of a core page runs axe on it in English and Portuguese, on the page at rest, and fails on a serious or critical violation, naming the elements (RIA-129, RIA-125). Not yet working end to end: in [the E2E run of 16 December](https://github.com/TQS-RiaRide/RIARide/actions/runs/49852474240) the axe checks of `change-bike-state.spec.ts` (bike actions menu) and `fleet-dashboard.spec.ts` failed, including on retry. It becomes Done when a green run that includes those specs is linked |
| T9 | GBFS feed contract test | V | Done | Section 5.5. The public GBFS v3.0 feed (RIA-1116) is validated against the [official GBFS v3.0 JSON schemas](../../../backend/src/test/resources/gbfs/v3.0/README.md), copied unchanged, by [`GbfsFeedIT`](../../../backend/src/test/java/com/riaride/fleet/internal/web/GbfsFeedIT.java) in the integration tests of every CI run |
| T10 | Further non-functional tests | V | Partial | Section 5.4. The `stress` and `soak` scenarios of [`book-and-start.js`](https://github.com/TQS-RiaRide/RIARide/blob/dev/load/book-and-start.js) (RIA-133) run from the [`Load`](https://github.com/TQS-RiaRide/RIARide/blob/dev/.github/workflows/load.yml) workflow; no run of either is recorded yet |
| Q1 | Static analysis and coverage dashboard | E | Done | Section 3.3. [SonarQube Cloud dashboard](https://sonarcloud.io/project/overview?id=TQS-RiaRide_RIARide), analysed by the SonarQube job of [`ci.yml`](../../../.github/workflows/ci.yml) on every pull request from this repository and every push to `main`, with the coverage exclusions in [`sonar-project.properties`](../../../sonar-project.properties); linked from the [README](../../../README.md). Agents read its results (section 6.4) |
| Q2 | Blocking quality gate on new code | E | Done | Section 3.3. The gate result is part of the required `CI result` check (RIA-160, [PR #51](https://github.com/TQS-RiaRide/RIARide/pull/51)); [PR #37](https://github.com/TQS-RiaRide/RIARide/pull/37) was blocked by a security rating of C until its dependencies were installed as hashed wheels |
| Q3 | Dependency vulnerability scanning | E | Done | [`dependabot.yml`](../../../.github/dependabot.yml) opens weekly update pull requests to `dev` for Maven, npm, pip, GitHub Actions and Docker Compose images. Per-build scan (section 3.4) in [`ci.yml`](../../../.github/workflows/ci.yml): OWASP Dependency-Check for the backend, `npm audit` for the frontend and `pip-audit` for the simulator (RIA-111). [CI run of PR #141](https://github.com/TQS-RiaRide/RIARide/actions/runs/47510021504) with all three passing; on that PR `npm audit` found a critical advisory in `cross-spawn`, fixed before merging, and Dependency-Check's only finding, a false positive below the threshold, is suppressed in [`dependency-check-suppressions.xml`](../../../backend/dependency-check-suppressions.xml) |
| Q4 | Peer code review | E | Done | [PR template](../../../.github/pull_request_template.md), section 3.2; branch protection on `dev` and `main` requires one approval (section 4.1) |
| Q5 | Contributor guidelines | E | Done | Section 3.1 |
| Q6 | Container image scanning or added security testing | V | Done | Section 3.4. Trivy scans each image before [`publish.yml`](../../../.github/workflows/publish.yml) pushes it, and a failing scan stops the push. In [the run of 15 December](https://github.com/TQS-RiaRide/RIARide/actions/runs/49468246394) the five images (backend, frontend, proxy, Keycloak and simulator) passed the scan and were pushed |
| D1 | Feature branches, protected main, merge by pull request | E | Done | Branch per story in use, merged into `dev` by pull request; `main` and `dev` protected; branch name and Jira key checked by [`pr-rules.yml`](../../../.github/workflows/pr-rules.yml), which [failed](https://github.com/TQS-RiaRide/RIARide/actions/runs/46535695494) on [PR #114](https://github.com/TQS-RiaRide/RIARide/pull/114) until its title carried the key (section 4.1). Blocked merges: [PR #37](https://github.com/TQS-RiaRide/RIARide/pull/37) by the required `CI result` check (Q2), and [PR #128](https://github.com/TQS-RiaRide/RIARide/pull/128), still blocked on 5 December by a failing `CI result`. Since 10 December `PR rules` is a required check on `dev` and `main` too (RIA-1119) |
| D2 | CI with quality gate, badge and failure notification | E | Done | [`ci.yml`](../../../.github/workflows/ci.yml) runs the backend, backend dependency scan, frontend, simulator, tools and SonarQube jobs and the `CI result` summary job on every push and pull request; the CI badge is in the [README](../../../README.md); GitHub emails the author when a run fails. Section 4.2 |
| D3 | Infrastructure as code | E | Partial | Section 4.2. [`infra/compose.yaml`](../../../infra/compose.yaml) describes the whole stack (PostgreSQL, Keycloak, Mosquitto, backend, frontend and simulator), used locally and by the end-to-end workflow; [`compose.deploy.yaml`](../../../infra/compose.deploy.yaml) adapts it to staging and production, and [`bootstrap-vm.sh`](../../../infra/deploy/bootstrap-vm.sh) set up the VM (RIA-98). The stack was deployed to the VM by [the `Deploy` run of 15 December](https://github.com/TQS-RiaRide/RIARide/actions/runs/49469443801). |
| D4 | Continuous delivery with representative data | E | Partial | Section 4.2. [`publish.yml`](../../../.github/workflows/publish.yml) deploys every green commit on `main` to staging through [`deploy.yml`](../../../.github/workflows/deploy.yml) (RIA-98). Evidence and its limit: `Publish` builds, scans and pushes the images on every green commit of `main`, but its automatic staging step failed in the three runs of 13 to 15 December (for example [15 December](https://github.com/TQS-RiaRide/RIARide/actions/runs/49468246394), where the images passed and the staging deploy step failed), so staging was deployed by running `Deploy` by hand (successful runs of [14 December](https://github.com/TQS-RiaRide/RIARide/actions/runs/49312915090) and [15 December](https://github.com/TQS-RiaRide/RIARide/actions/runs/49469443801)). The automatic path is therefore not yet shown working. Representative data: the `demo` profile loads [synthetic demo data](../../../infra/README.md#demo-data) (RIA-124), checked by `DemoDataIT`; no run is linked that shows the data loaded on the VM |
| D5 | Separate staging and production | V | Partial | Section 4.2. [`release.yml`](../../../.github/workflows/release.yml) promotes the staging images to production on an iteration tag, after approval. The only run, on the tag `iter4` ([run](https://github.com/TQS-RiaRide/RIARide/actions/runs/49043196166)), failed at *Tag the staging images* because `Publish` had not yet pushed that commit's images, so production has not been deployed |
| D6 | Observability with SLO alerts | V | Partial | Section 4.3. Prometheus, Loki and the Grafana dashboards [technical metrics](../../../infra/monitoring/grafana/dashboards/technical-metrics.json) (RIA-123, RIA-143) and [deployment](../../../infra/monitoring/grafana/dashboards/riaride-deployment.json) (RIA-175) run in the local stack ([`monitoring` profile](../../../infra/README.md#monitoring)) and in staging; tested by [`ObservabilityIT`](../../../backend/src/test/java/com/riaride/observability/ObservabilityIT.java), [`DatabaseUnavailableIT`](../../../backend/src/test/java/com/riaride/observability/DatabaseUnavailableIT.java) and [`PrometheusMetricsIT`](../../../backend/src/test/java/com/riaride/backoffice/internal/web/PrometheusMetricsIT.java); failure scenario in [`evidence/ria-175-database-down.md`](evidence/ria-175-database-down.md). Grafana alert rules on the four SLOs ([`slo-rules.yaml`](../../../infra/monitoring/grafana/provisioning/alerting/slo-rules.yaml), RIA-143), emailed to the team, tested with promtool ([`slo-rules.test.yml`](../../../infra/monitoring/alerting-tests/slo-rules.test.yml)) and checked as loaded by Grafana ([`check-grafana-provisioning.sh`](../../../infra/monitoring/alerting-tests/check-grafana-provisioning.sh)) in *Infra lint*; an alert fired and emailed in the local stack, [`evidence/ria-143-alert-local.md`](evidence/ria-143-alert-local.md). Missing: an alert fired in staging |
| AI1 | Team AI policy and declaration of AI use | E | Done | Sections 6.1 and 6.2 |
| AI2 | Versioned agent instructions | E | Done | [`AGENTS.md`](../../../AGENTS.md) → [`CLAUDE.md`](../../../CLAUDE.md), covering style, definition of done, test rules, backend and frontend build commands and the limits on agents' Jira and SonarQube access. Sections 6.3 and 6.4 |
| AI3 | AI-assisted code review | E | Done | [`ai-review.yml`](../../../.github/workflows/ai-review.yml) and [`docs/ai-review.md`](../../ai-review.md). Evidence: [#25](https://github.com/TQS-RiaRide/RIARide/pull/25), where the Claude review's finding is recorded as partly accepted in the AI review findings table, and [#40](https://github.com/TQS-RiaRide/RIARide/pull/40). Findings are counted by severity and decision with [`tools/ai-review-findings`](../../../tools/ai-review-findings/README.md) (RIA-108). Section 6.6 |
| AI4 | Specification-driven generation (≥ 2 stories) | E | Done | Section 6.5. Story 1, RIA-56 Register a hub ([PR #35](https://github.com/TQS-RiaRide/RIARide/pull/35)), generated from its approved Gherkin scenarios; story 2, RIA-93 Assign a ticket to a technician ([PR #98](https://github.com/TQS-RiaRide/RIARide/pull/98)), generated from an OpenSpec change proposal reviewed by the team. Both through the agent flow of section 6.3, with the human review's corrections recorded in section 6.5 |
| AI5 | Critical analysis of AI's contribution | E | Done | Section 6.7: the counts of 301 merged pull requests (labels, 701 findings by severity and decision, `fix` share), the agents' actions in Jira and SonarQube, and the team's reflection. Section 5.5 compares the agent-written code of RIA-93 with the human-written code by mutation score |
| AI6 | Coordination of several agents | V | Done | Section 6.3: the agents are defined in [`.claude/agents/`](../../../.claude/agents/), first used for RIA-56 ([PR #35](https://github.com/TQS-RiaRide/RIARide/pull/35)), and the `Agent boundaries` CI check enforces their roles |
| AI7 | Agents in the CI pipeline | V | Done | Section 6.6: [`ai-pr-summary.yml`](../../../.github/workflows/ai-pr-summary.yml) and [`ai-failure-triage.yml`](../../../.github/workflows/ai-failure-triage.yml) (RIA-140), running since the I3 release. Summary: [comment on PR #141](https://github.com/TQS-RiaRide/RIARide/pull/141#issuecomment-7436720371), which rates the change Medium risk because it changes the required `CI result` gate, and [comment on PR #148](https://github.com/TQS-RiaRide/RIARide/pull/148#issuecomment-7441352111). Triage: [comment on PR #128](https://github.com/TQS-RiaRide/RIARide/pull/128#issuecomment-7424110091) and [comment on PR #141](https://github.com/TQS-RiaRide/RIARide/pull/141#issuecomment-7437107598), which told a likely flaky Stripe test apart from an NVD outage; the flaky test is followed up in RIA-1089 (PR #142). The AI review job counts as AI3, not here |

## 2. Project management

### 2.1 Assigned roles

| Role | Team member |
|---|---|
| Team Coordinator | Maria Mané |
| Product Owner | Inês Lourenço |
| QA Engineer | Martim Gil |
| DevOps Master | Tomás Xavier |

Every member also develops stories.

### 2.2 Backlog grooming and progress monitoring

- **Backlog:** Jira project `RIA`, one epic per area, user stories as work items. The Product Owner keeps the backlog ordered by business value.
- **Iterations:** one-week sprints, I1 to I5, starting on the day of the in-class checkpoint.
- **Grooming (backlog refinement):** 30 minutes right after each checkpoint, before planning. The Product Owner and the team clarify the top stories, write their acceptance criteria (Gherkin scenarios for core stories, approved by the Product Owner), split stories that do not fit an iteration, and estimate them.
- **Estimation:** story points on the Fibonacci scale (1, 2, 3, 5, 8, 13), by planning poker. A story above 8 is split.
- **Planning:** the team pulls groomed stories into the sprint up to its recent velocity. Only stories with points and acceptance criteria enter a sprint.
- **Acceptance:** the Product Owner moves a story to *Done* when it meets the definition of done (section 4.1).
- **Jira and Git:** the story key appears in the branch name, every commit and the pull request title (section 4.1). The GitHub for Jira app shows branches, commits and PRs in each story's development panel.
- **Jira and agents:** coding agents read the story and its acceptance criteria from Jira and comment on it, within the limits of section 6.4.
- **Progress:** the burndown chart is reviewed mid-week by the Team Coordinator, and burndown and velocity are shown at each checkpoint.

Velocity, from the story points in Jira (a story counts in the sprint it was closed in; the rest was carried over). The dates are those of the Jira sprints, which close a day after the course schedule used in the Product Specification (I4 is 1–8 Dec there). "Stories" counts the stories committed to the sprint, not those completed:

| Sprint | Stories committed | Points committed | Points completed |
|---|---|---|---|
| I2 (17–24 Nov) | 10 | 46 | 14 |
| I3 (24 Nov–2 Dec) | 21 | 92 | 70 |
| I4 (2–9 Dec) | 15 | 56 | 27 |

Six of I2's ten stories were closed in I3 and one in I4, and five of I4's stories were carried to I5, so the committed scope of each sprint has been larger than what the team closes in a week.

### 2.3 Requirements coverage tracking

- **Source of truth:** Gherkin scenarios live in the repository, never edited in Jira.
- **Linking:** each scenario is tagged with its story key (`@RIA-31`), so Xray links the Test it creates to that story. Xray creates one Test per scenario, so a Test key belongs to a single scenario. Each story planned for an iteration has one Test created in Jira beforehand (for I2, RIA-147 to RIA-156; for I3, RIA-152 for RIA-55, RIA-177 for RIA-92 and RIA-178 to RIA-188 for the other I3 stories): only the story's main scenario, the first in its feature file, carries that key (`@RIA-50 @TEST_RIA-147`), so the import updates that Test instead of creating a duplicate. The story's other scenarios carry only the story key, and the first import creates their Tests, linked to the story. JUnit tests that verify a story declare it with `@Requirement("RIA-31")` from the Xray JUnit extensions, on each test method (the extensions ignore it on the class). CI sends every JUnit result to Xray through the extensions' report, so tests without a story are imported too, unlinked. Frontend tests declare their story with `requirement('RIA-31')` from `frontend/src/test/xray.ts`, once per test: at the top of the file or of one `describe` block. The simulator's tests declare it per test module in `simulator/tests/conftest.py`; only the contract and broker tests verify a story (RIA-58). Xray only accepts stories as requirements: a key of a task, epic or subtask makes it reject the whole report, so a test that verifies a task (an adapter, a setup) is linked to the story it serves, or to none. This happened twice (RIA-62 in I2, RIA-107 and RIA-101 in I3), so a reviewer of a pull request that adds a requirement runs `git grep -hoE "(@Requirement\(\"|requirement\('|description: '|: \")RIA-[0-9]+|@RIA-[0-9]+" -- backend/src/test frontend/src simulator/tests e2e | grep -oE "RIA-[0-9]+" | sort -u` (it covers `@Requirement`, `requirement()`, Gherkin tags, the Playwright `requirements` annotations and the simulator's `STORY_BY_MODULE`) and checks in Jira that every key listed is a story.
- **Import:** after every CI run of a push to `dev` or `main`, the `Xray import` workflow sends the JUnit XML and Cucumber JSON reports to the Xray Cloud API. Xray imports each format through its own endpoint, so a run creates up to four Test Executions: one for the backend JUnit reports, one for the frontend's Vitest JUnit report, one for the simulator's pytest JUnit reports and one for Cucumber. Each Test Execution's summary names the branch, the CI run number, the report and the commit, and it carries the labels `ci-<branch>` and `ci-<report>`, so the results of `dev` during the iteration and of the release on `main` can be told apart. Each import runs even if an earlier one failed, so one rejected report does not hide the others, and the job still fails. To import a run again after a failure, start the workflow by hand with the id of a completed CI run of a push to `dev` or `main`; the results go to the Test Plan in `XRAY_TEST_PLAN_KEY` at that moment, not to the plan of the run's iteration. Re-importing only helps when the reports themselves were valid: a run whose tests name a task as their requirement fails again. Xray Cloud processes imports one after another and its gateway answers 504, or closes the connection, after about three minutes while a large import still finishes. The `mikepenz/xray-action` used until RIA-133 sent the report again on such an answer (up to three times, whatever `importRetryLimit` said), and each send became another Test Execution and lengthened Xray's queue, so from 14 December most imports failed. The imports now go through [`tools/xray-import`](../../../tools/xray-import/README.md), which sends each report at most once (a 429 excepted, which Xray did not process) and labels its Test Execution `ci-run-<CI run id>-<report>`: on an unclear answer it waits up to 30 minutes for that label to appear instead of sending again, and it skips a report whose label already exists, so importing a run again never creates a duplicate. The workflow runs one import at a time (concurrency group `xray-import`); a newer CI run waiting for it replaces an older one that has not started. The automatic import always runs the workflow as it is on `main`, so a change to it applies from the next release; GitHub offers the manual run only once the workflow is on `main`, and then from any branch, so it is started from `main`. The pytest tests carry their story in a `requirements` property, recorded by `simulator/tests/conftest.py`. The workflow reads the organization secrets `XRAY_CLIENT_ID` and `XRAY_CLIENT_SECRET` and the organization variable `XRAY_TEST_PLAN_KEY`, and fails with a clear message if any of them is empty. The end-to-end tests run in their own workflow ([`e2e.yml`](../../../.github/workflows/e2e.yml)), so on `main` that workflow imports its Playwright JUnit report into the same Test Plan with the same script, as a fifth Test Execution labelled `e2e-run-<run id>-<attempt>`; each Playwright test names its story in a `requirements` annotation, written as a JUnit property.
- **Plans:** one Test Plan per iteration groups the Test Executions of that iteration. At the start of each iteration, the QA Engineer creates the new Test Plan and updates `XRAY_TEST_PLAN_KEY` to its key; until then, executions go to the previous iteration's plan.
- **Versions:** each release has a Jira version named after its tag (`iter4`, `final_v1`). Before `dev` is merged into `main` for a release, the QA Engineer creates the version in Jira and sets the organization or repository variable `XRAY_FIX_VERSION` to its name; the imports of `main` (CI and E2E) then set it as the fix version of their Test Executions, so coverage can be analysed by version. Imports of `dev` never carry it. The version must exist first, because Jira does not accept an unknown one; with the variable empty, no fix version is sent.
- **Coverage:** the Xray requirement coverage report is checked at each checkpoint. A story without linked tests is not *Done*; any exception is explained in the story. After the import of each iteration's release, the QA Engineer exports the Traceability report of that iteration's stories, filtered by its Test Plan, to PDF in `docs/reports/qa-manual/evidence/` and links it from the PM5 row of the compliance table.

## 3. Code quality management

### 3.1 Guidelines for contributors

These guidelines are short on purpose: they state the key choices, and the referenced style guides cover the rest. Formatting is checked by tools in CI, so reviews do not discuss it.

**Language and data**

- All code, comments, commits and documentation are in English. The UI is translated into Portuguese and English.
- No secrets in the repository: they live in GitHub Secrets or local `.env` files that are not committed. Test and seed data are synthetic, with fictional names only.

**Backend (Java 21, Spring Boot)**

- Style: [Google Java Style](https://google.github.io/styleguide/javaguide.html), applied by [Spotless](https://github.com/diffplug/spotless) with google-java-format. `./mvnw spotless:apply` formats the code; `spotless:check` fails the build when the code is not formatted.
- The rules google-java-format does not apply, such as naming, the 100-column limit for string literals and the order of overloaded methods, are checked by [Checkstyle](https://checkstyle.org/) with Google's checks (`backend/config/checkstyle/google_checks.xml`, Checkstyle 10.26.1). `./mvnw checkstyle:check` runs it; it also runs in `verify` and CI, and fails the build on any violation, in main and test code. The copy differs from Checkstyle's in two properties, where the check is stricter than the guide: two capitals in a row are allowed (one-letter words in camel case, such as `notATechnician`, and the `IT` suffix of integration tests), and method names only need to be lowerCamelCase (`aPaidPass`). Every public type and method of the production code has Javadoc (guide 7.3), and Checkstyle fails the build when one is missing. In test code the test name, or the Gherkin step a method implements, documents it, so Javadoc is not required there. The remaining exceptions, each with its reason, are in `backend/config/checkstyle/checkstyle-suppressions.xml`.
- Package by domain module (Spring Modulith), not by layer. A module exposes only its API package; other modules must not use its internals. Ports and adapters are used only at external integrations (MQTT, Stripe, Keycloak).
- Constructor injection only; no field injection.
- Domain rules live in the domain classes and services, not in controllers. Controllers validate input (Bean Validation) and map to DTOs.
- Errors reach clients as RFC 9457 problem details, with no stack traces or internal data.
- Time comes from an injected `java.time.Clock`, so time rules can be tested.

**Frontend (React, TypeScript)**

- TypeScript `strict` mode; no `any` without a comment explaining why.
- [typescript-eslint](https://typescript-eslint.io/) strict rules and `eslint-plugin-react-hooks`; formatting by [Prettier](https://prettier.io/).
- Organize by feature, not by file type. UI text goes through the translation files, never hard-coded.

**Simulator (Python)**

- [PEP 8](https://peps.python.org/pep-0008/) through [ruff](https://docs.astral.sh/ruff/) for linting and formatting; type hints on public functions.

**Tests**

- Arrange, act, assert, with names that state the behaviour: `shouldRejectBookingWhenBatteryBelow20Percent`.
- One behaviour per test; no logic or sleeps in tests. Use deterministic waits and fixed clocks for time rules.
- Gherkin scenarios are tagged with the story key and the business rule they cover, for example `@RIA-31 @BR1`. The rule IDs (BR1 to BR13) are in the business rules table of [`CLAUDE.md`](../../../CLAUDE.md).

### 3.2 Code review practice

- **When:** every change to `dev` or `main` goes through a pull request. No direct pushes.
- **Who approves:** at least one team member other than the author. The author merges after approval and a green CI. Agents never approve or merge.
- **AI review:** each non-draft pull request receives an advisory review from Claude ([`docs/ai-review.md`](../../ai-review.md)), with findings tagged `CRITICAL`, `HIGH`, `MEDIUM` or `LOW`. The author records each finding in the PR template's *AI review findings* table: the finding starts with its severity (`HIGH: ...`), then the decision (Accepted, Accepted in part, Rejected or Deferred) and the reason. The human reviewer checks that table before approving. [`tools/ai-review-findings`](../../../tools/ai-review-findings/README.md) counts the findings of every pull request by severity and decision (section 6.7).

**Review checklist**

- [ ] The pull request names the story key, and the change matches the story's acceptance criteria.
- [ ] The tests required by the definition of done exist and test behaviour, not implementation details.
- [ ] Business rules sit in the domain, not in controllers or the UI.
- [ ] Module boundaries are respected; external systems are reached only through their adapter.
- [ ] Input is validated at the boundary; errors are handled and do not leak internal data.
- [ ] No secrets, credentials or personal data; test data is synthetic.
- [ ] Security hotspots raised by SonarQube on this change are reviewed.
- [ ] The AI review findings table is filled in, each finding starts with its severity, and the reasons for rejections are sound.
- [ ] The pull request has its AI label (section 6.2); the `AI label` check fails without it.
- [ ] Documentation that the change affects is updated (API documentation, `CLAUDE.md`, this manual).
- [ ] The reviewer can explain the change; anyone may be asked to explain any merged code.

### 3.3 Static analysis and quality gates

SonarQube Cloud, on the free plan for open-source projects, analyzes every pull request from this repository and every push to `main` from GitHub Actions ([ADR 0014](../../architecture/adr/0014-sqa-tools.md)). It imports coverage from JaCoCo (backend), Vitest LCOV (frontend) and pytest-cov (simulator).

**Quality gate on new code**

| Condition | Threshold | Rationale |
|---|---|---|
| Coverage | ≥ 80 % | SonarQube's default. Business rules are written test first, so they reach it naturally; the 20 % margin absorbs glue code that is better tested by integration tests than by mocks |
| Duplicated lines | ≤ 3 % | SonarQube's default; duplication in new code is cheap to avoid |
| Reliability rating | A | No new bugs |
| Security rating | A | No new vulnerabilities |
| Maintainability rating | A | Technical debt stays below 5 % of the new code's development cost |
| Security hotspots reviewed | 100 % | Each hotspot is a human decision, not left open |

The gate applies to new code only, so old code improves as it is changed and the gate never blocks on history. Overall metrics are followed on the dashboard but do not block. Agents read the gate status and the issues of a pull request to propose fixes, but only people review hotspots or change the gate (section 6.4).

**Coverage exclusions:** only by path, listed in `sonar.coverage.exclusions` in [`sonar-project.properties`](../../../sonar-project.properties) and mirrored in the JaCoCo report ([`backend/pom.xml`](../../../backend/pom.xml)), Vitest ([`frontend/vite.config.ts`](../../../frontend/vite.config.ts)) and coverage.py ([`simulator/pyproject.toml`](../../../simulator/pyproject.toml)), so a local report shows the same figure as SonarQube:

| Excluded | Pattern |
|---|---|
| Entry points | `RiaRideApplication.java`, `frontend/src/main.tsx` (the simulator's `__main__.py` stays measured, because `run()` has logic; only `main()` and the `__main__` block carry `# pragma: no cover`) |
| Spring configuration classes that only wire beans | Named one by one: `ClockConfiguration`, `AccountsConfiguration`, `KeycloakConfiguration`, `FleetConfiguration`, `TripsConfiguration`, `DisabledMqttConfiguration`, `TelemetryMqttConfiguration` |
| Generated code | `*.gen.*` |
| Test code | Left out of the analysis entirely (`sonar.exclusions`) |

A file with logic is measured, even if it is configuration or a data record: `SecurityConfiguration` (the access rules), `StripeConfiguration` (the test mode key check), the `*Properties` classes (some hide secrets in `toString`) and the request and response records of the web adapters (they map and default values) all count. Configuration classes are listed by name rather than by a `*Configuration` pattern, so a new one is measured until someone decides to exclude it. Adding an exclusion is a change to this manual, reviewed like any other.

Coverage says which lines ran, not whether a test would catch a bug, and AI-generated tests can reach 80 % with weak assertions. Reviewers therefore check that tests assert behaviour (review checklist, section 3.2).

**Blocking:** the SonarQube job is part of the `CI result` check, which is required in the branch protection of `main` and `dev`, so a failing gate blocks the merge. GitHub gives no secrets to pull requests from Dependabot or from a fork, so the analysis cannot run on them: it is skipped, `CI result` passes with a notice that the gate was not checked, and the gate runs on the next push to `main` after the merge. Evidence: [PR #37](https://github.com/TQS-RiaRide/RIARide/pull/37) failed the gate (security rating C, from installing the simulator dependencies without hashes) and could not be merged until the fix; the results are on the [SonarQube Cloud dashboard](https://sonarcloud.io/project/overview?id=TQS-RiaRide_RIARide).

### 3.4 Other rules in code inspection

**Security**

| Check | Tool | When | Fails on |
|---|---|---|---|
| Code issues and hotspots | SonarQube | Every PR and push | Quality gate (section 3.3) |
| Backend dependencies | OWASP Dependency-Check | Every pull request and every push to `dev` and `main` (a push to another branch skips it: its pull request scans the same code) | CVSS ≥ 7 |
| Frontend dependencies | `npm audit --audit-level=high` | Every build | High or critical |
| Simulator dependencies | `pip-audit` | Every build | Any known vulnerability (pip-audit has no severity filter; the simulator has few dependencies, so this stays manageable) |
| Dependency updates | Dependabot (Maven, npm for the frontend and the end-to-end tests, pip for the simulator and the tools, GitHub Actions, Docker Compose images) | Weekly | Opens PRs to `dev` |
| Container images (Q6) | Trivy | Before each image push | HIGH or CRITICAL with a fix available |
| Secrets | GitHub secret scanning with push protection, enabled by the DevOps Master (free for public repositories) | Every push | Blocks pushes with known secret formats |

Dependency-Check scans the backend's compile and runtime dependencies (test-only ones are not in the image) against the NVD and the CISA list of known exploited vulnerabilities; its suppressions are in [`backend/dependency-check-suppressions.xml`](../../../backend/dependency-check-suppressions.xml). An NVD API key in the `NVD_API_KEY` Actions secret speeds up the NVD download; without one the scan still runs, more slowly.

The thresholds for Dependency-Check and `npm audit` (CVSS ≥ 7, high) block what is likely exploitable without stopping every build for low-risk findings, which Dependabot still raises as update pull requests.

The author of a pull request fixes or justifies each finding before merging; a justified exception (for example, a vulnerability with no fix, in code the project does not call) is suppressed in the tool's configuration with a comment and recorded in the pull request. The QA Engineer reviews open findings and suppressions before each iteration tag.

**Accessibility**

The web UI targets WCAG 2.1 level AA. Playwright runs axe (`@axe-core/playwright`) on the core pages, and a page fails with any `serious` or `critical` violation (section 5.4). Automated checks find only part of the WCAG failures, so the exploratory sessions (section 5.6) include keyboard-only use of the guest flow.

**Data protection (GDPR)**

The platform stores guests' email, password, stay and trip history, which is personal data even in a demo.

- Collect only what the flows need: no name, address or document number for guests.
- Passwords are held by Keycloak only; card data stays in Stripe and never reaches the backend.
- A trip records its start and end hubs and times. Telemetry is not stored as a history: each reading only updates the bike's latest state on `vehicle` (battery, lock state, reported hub and position, RIA-58), and the reading itself is handled in memory and not kept in the event publication registry (only the overtime charge's events are, and they are deleted once handled). So no stored data rebuilds a guest's route between the two hubs of a trip.
- Logs and error responses contain no email, password, token or stay code, nor the guest name a hotel registers. [`PersonalDataNotExposedIT`](../../../backend/src/test/java/com/riaride/security/PersonalDataNotExposedIT.java) drives guest sign-up, stay registration and token checks through each outcome they can reach, with synthetic values, and fails if any of them appears in the application's output or in an error response (RIA-141).
- Seed, test and demo data are synthetic (section 3.1); real data is never loaded into any environment.

## 4. Continuous delivery pipeline (CI/CD) and observability

### 4.1 Development workflow

**Coding workflow**

The team works with two long-lived branches. `dev` is the integration branch: each story is developed in its own short-lived branch and merged into `dev`. `main` is the release branch: it is always deployable, and it receives `dev` through a pull request at the end of each iteration, before the iteration tag. Every merge to `main` that passes CI deploys to staging (section 4.2); continuous delivery moved from I3 to I4, and the first deployment waits for the VM's runner.

1. Take a story from the sprint in Jira and move it to *In progress*.
2. Create a branch from `dev` named `<type>/RIA-<n>-<short-description>`, for example `feat/RIA-31-book-vehicle`. Types: `feat`, `fix`, `refactor`, `test`, `docs`, `chore`, `ci`, `perf`. The `PR rules` check ([`pr-rules.yml`](../../../.github/workflows/pr-rules.yml)) fails a pull request to `dev` or `main` whose branch does not follow this pattern or whose title has no Jira key. Dependabot pull requests and the release pull request from `dev` to `main` are exempt.
3. Commit with [Conventional Commits](https://www.conventionalcommits.org/) and the story key: `feat: RIA-31 add booking endpoint`. For TDD components, commit the failing test before the implementation.
4. Open a pull request to `dev` with the template and the AI label. Use a draft while the work is incomplete; the AI review runs when it is marked ready.
5. Address the CI results, the AI review and the human review.
6. Merge with a **merge commit**, not squash, so that test-first commits stay visible in the history of `dev` and `main`. Delete the branch.
7. At the end of the iteration, the DevOps Master opens a pull request from `dev` to `main`. It follows the same review and checks, and is also merged with a merge commit; the iteration tag is then set on `main`.

**Branch protection on `main` and `dev`** (set by the DevOps Master, same rules on both):

- pull request required, with at least one approval;
- stale approvals dismissed when new commits are pushed;
- required status checks: `CI result` (the CI summary job, section 4.2), which also fails when the SonarQube quality gate fails (Q2), `Exactly one AI label` (sections 3.2 and 6.2) and `PR rules` (branch name and Jira key, step 2 above; required since RIA-1119);
- branch up to date before merging;
- all review conversations resolved before merging;
- no force pushes, no deletions, no bypass for administrators.

The repository allows only merge commits; squash and rebase merging are disabled.

Nobody pushes directly to `dev` or `main`.

**AI in the workflow:** see section 6.1.

**Definition of done**

A story is done when all of the following hold:

1. Its acceptance criteria are met. For core stories, they are Gherkin scenarios automated with Cucumber.
2. New business logic is covered by unit tests.
3. What the story touches is covered by integration tests: REST API, persistence (Testcontainers), the simulator adapter or the payment adapter.
4. If the story changes a core UI flow, a Playwright end-to-end test covers it. These tests run outside the regular build, so the author runs the end-to-end workflow on demand on the branch and links the green run in the pull request; the reviewer checks the link.
5. CI passes: build, unit and integration tests, the SonarQube quality gate, and the dependency scan with no unresolved HIGH or CRITICAL finding.
6. Another member approved the pull request, and the AI review findings table is filled in.
7. The story's tests are linked to it in Xray.
8. Affected documentation is updated: API documentation, `CLAUDE.md` when commands or rules change, and this manual when a practice changes.
9. From I4, the change is deployed from `main` (continuous delivery moved from I3 to I4).
10. The Product Owner accepted the story in Jira.

### 4.2 CI/CD pipeline and tools

**Continuous integration** (GitHub Actions, on every push and pull request)

| Job ([`ci.yml`](../../../.github/workflows/ci.yml)) | Steps |
|---|---|
| Backend build & tests | Spotless check → Checkstyle → unit tests (Surefire) → integration and Cucumber tests (Failsafe, Testcontainers) → JaCoCo report → Docker image build |
| Backend dependency scan | OWASP Dependency-Check (`./mvnw dependency-check:check`), in its own job so the NVD download does not hold up the tests; the NVD data is cached between runs. It runs on every pull request and every push to `dev` and `main`; a push to another branch skips it, since its pull request scans the same code |
| Frontend build & tests | `npm audit` → ESLint → Prettier check → Vitest with coverage → build |
| Simulator lint & tests | ruff (lint and format) → unit tests → broker integration tests (Testcontainers) → `pip-audit` → Docker image build |
| Tools lint & tests | ruff → pytest with coverage, for the AI review findings script (section 6.7); it has no runtime dependencies to audit |
| SonarQube analysis | Once the four jobs above pass, one analysis of the whole repository with their coverage reports (section 3.3). It runs on every pull request from this repository, except Dependabot's, and on every push to `main` |

The AI agents run in workflows of their own, outside `CI result` and advisory only (section 6.6).

The workflow always starts, and the four build jobs run in parallel on every push and pull request with no condition, so a missing or moved project file fails its job instead of skipping it. Only two jobs may be skipped, for the reasons in the table: the dependency scan, on a push to a branch other than `dev` and `main`, and the SonarQube analysis, on such a push and on Dependabot and fork pull requests. A final summary job, `CI result`, depends on all of them, runs with `if: always()` and fails unless every build job's result is `success`; it accepts those two skips, with a notice in the run, and fails on any other `failure`, `cancelled` or `skipped` result. Without `if: always()`, the summary job would itself be skipped when a component job fails, and branch protection treats a skipped required check as passing. It is the required status check. Path filters at workflow level are not used, because a workflow that never starts would leave a required check waiting forever. After every CI run of a push to `dev` or `main`, the [`Xray import`](../../../.github/workflows/xray-import.yml) workflow sends the test reports to Xray (section 2.3).

- **Failure notification:** GitHub Actions emails the author of the push or pull request when a run fails.
- **Badge:** the CI status badge for `main` is shown in the README.

**Continuous delivery**

- **Infrastructure as code:** Docker Compose files in the repository describe each environment: reverse proxy with the frontend build, backend, PostgreSQL, Keycloak, Mosquitto, simulator, Prometheus and Grafana. Environment differences are variables and secrets of the GitHub environments, never files on the VM or in the repository. The monitoring stack (Prometheus, Loki, Alloy and Grafana, the `monitoring` profile) runs in the local stack and in staging; production does not run it until the VM's memory with both stacks is measured (*Capacity*, below).
- **Images:** a merge to `main` builds the images, scans them with Trivy and pushes them to the GitHub Container Registry.
- **Staging:** every merge to `main` deploys automatically to staging.
- **Production:** a release tag (`iter1`, ..., `final_v1`, or `v<major>.<minor>.<patch>`) promotes the images already running in staging to production, after a manual approval in a GitHub Environment. The same image goes to both environments; nothing is rebuilt.
- **Runner:** deployment runs on a self-hosted GitHub Actions runner on the university VM, so the VM does not need to accept connections from GitHub. The repository is public, and a self-hosted runner would run code from any pull request that reaches it, so it is restricted. A runner label alone is not enough, because a workflow edited on any branch could target it with `runs-on: [self-hosted, deploy]` and no `environment:`. Therefore the runner is in a dedicated runner group limited to this repository and to selected workflows (the deploy workflow on `refs/heads/main` and on tags); the deploy jobs also run through a protected GitHub Environment; the repository requires approval for workflow runs from all outside collaborators; and the runner runs as an unprivileged user with no access beyond the Compose stacks. If the organization's plan does not allow restricting a runner group to selected workflows, this section will record it, with the residual risk that a team member's branch can reach the runner.
- **Capacity:** staging and production are two Compose stacks on the same VM. Before D5, the DevOps Master checks that the VM can run both (each with PostgreSQL, Keycloak and the monitoring stack); monitoring is already shared (one stack for both) and, if the VM still cannot hold both, staging stops between uses.
- **Representative data:** the `demo` profile loads synthetic seed data through Flyway, a repeatable migration in `db/demo` ([infra README](../../../infra/README.md#demo-data), RIA-124): the three Marés hotels, eight hubs, 45 e-bikes in the lifecycle states a demo shows, maintenance tickets, stays, a linked demo guest with an active pass and past trips, suggested routes, and a full past month of guests, passes, trips, overtime charges, deposit refunds and closed tickets, so the guest dashboard, the operator's tickets and the hotel KPIs all have data. The simulator emits telemetry for the seeded vehicles, and `DemoDataIT` checks that the seed and the simulator's fleet stay in step. Staging and production run with this profile (RIA-1144): the data is loaded once, the backend applies the seed again daily to extend the demo stays and add each month that ends, without duplicating anything, and each deploy creates the demo users that do not exist yet, with one password secret per role (an existing account is never modified; production creates staff accounts only when their secret is set) ([deploy README](../../../infra/deploy/README.md#demo-data-and-users)).

Pipeline definition: [`publish.yml`](../../../.github/workflows/publish.yml) (staging), [`release.yml`](../../../.github/workflows/release.yml) (production) and [`deploy.yml`](../../../.github/workflows/deploy.yml), with [`logs.yml`](../../../.github/workflows/logs.yml) and [`clean.yml`](../../../.github/workflows/clean.yml) for operations. Secrets are GitHub environment secrets, never files on the VM. Stacks: [`compose.deploy.yaml`](../../../infra/compose.deploy.yaml) on top of [`compose.yaml`](../../../infra/compose.yaml). VM setup and the required GitHub settings: [`infra/deploy/README.md`](../../../infra/deploy/README.md). The runner and the stacks run under rootless Docker as the unprivileged user `riaride-deploy`. *Links to recent runs will be added once the VM runs them.*

### 4.3 System observability

- **Collection:** the meters are exposed in Prometheus format at `/actuator/prometheus` on the backend's management port (9081), which Compose does not publish, so only Prometheus reaches it on the Compose network (RIA-175); the public port answers only `/actuator/health`, with the status and no details. The RIA-123 meters are the global API latency p95, the request and server error counters, and the latest telemetry lag (time from the simulator's event timestamp to its processing); the metrics page reads the same meters. The telemetry lag gauge is the latest reading's; after more than 30 s with no reading it becomes the age of that reading, so it grows while the simulator is stopped (RIA-1136). Every reading's lag also goes into the histogram `riaride_telemetry_reading_lag_seconds`, with a bucket at the 5 s target, from which Prometheus takes the SLO3 p95 (RIA-143). The gauges `riaride_trips_active` and `riaride_reservations_active` are the trips starting or in use and the reservations holding a bike; the backend counts them every 15 s, so a scrape never waits for the database, and a count that fails shows no value (RIA-143). The default JVM (`jvm_*`, `process_*`, `system_*`), HikariCP (`hikaricp_*`), Tomcat and `http_server_requests` meters (with histogram buckets, for the latency and errors per endpoint) are exposed on the same endpoint, with `riaride_health_up`, the health status of the backend, the database, Keycloak and MQTT (RIA-175).
- **Logs:** the backend logs one JSON object per line in its container (Elastic Common Schema). Micrometer Tracing gives every request a trace id, written on each of its log lines and returned in every problem detail as `traceId`. Grafana Alloy sends the logs of every container to Loki, kept for 7 days ([ADR 0015](../../architecture/adr/0015-loki-logs.md)). Log lines hold no email, password, token or stay code (section 3.4).
- **Dashboards:** Grafana, with dashboards versioned in the repository and provisioned on start: *RiaRide technical metrics* (RIA-123), with the API latency, the error rate, the telemetry lag and its p95, and the active trips and bookings (RIA-143), and *RiaRide deployment* (RIA-175), which shows the status of each component, memory, CPU, database pool, requests per second, p95 latency, error rate, failed requests per endpoint, and the backend's logs filtered by level and trace id. The monitoring stack runs in the local stack (`monitoring` profile) and in staging, where Grafana is at `<PUBLIC_URL>/grafana/` behind its own login ([deploy README](../../../infra/deploy/README.md#monitoring)); production does not run it yet (section 4.2, *Capacity*). The hotel backoffice reads the technical metrics (API latency, error rate, telemetry lag) from the same meters.
- **Diagnosing a failure:** take the `traceId` of the failing answer (the problem detail, or the browser's network tab), paste it in the deployment dashboard's "Trace id" box, and the logs panel shows every line of that request, with the exception and its stack trace; a trace id in a log line links to the same search. A request that cannot reach the database answers 503. The failure scenario (database stopped) is recorded in `docs/reports/qa-manual/evidence/` and linked from the D6 row of the compliance table.
- **Alerts:** Grafana alert rules on the SLOs, provisioned on start from [`slo-rules.yaml`](../../../infra/monitoring/grafana/provisioning/alerting/slo-rules.yaml), with an email contact point and the notification policy in [`notifications.yaml`](../../../infra/monitoring/grafana/provisioning/alerting/notifications.yaml) (RIA-143). Each rule is a Prometheus query and a threshold on it, held for a pending period. Grafana has no offline tester, so [`run.sh`](../../../infra/monitoring/alerting-tests/run.sh) turns the rules into the equivalent Prometheus rules and runs `promtool test rules` on them with [`slo-rules.test.yml`](../../../infra/monitoring/alerting-tests/slo-rules.test.yml): each rule fires just above its target once its pending period has passed and not a minute earlier, and stays quiet exactly at the target, with no traffic, and on what the SLO leaves out (4xx answers, Actuator, other endpoints, the second scrape target). [`check-grafana-provisioning.sh`](../../../infra/monitoring/alerting-tests/check-grafana-provisioning.sh) starts Grafana and checks that it loaded the five rules with their queries, the contact point with its addresses and the policy, and that its log shows none of the email settings, which the *Logs* workflow would publish. Both run in the *Infra lint* workflow on every change to `infra/`. The email goes through an SMTP account; its settings and the recipients are secrets of the GitHub environment (`SMTP_HOST`, `SMTP_USER`, `SMTP_PASSWORD`, `SMTP_FROM`, `ALERT_EMAIL_TO`), required wherever monitoring runs, so no address is in the repository. The alerts run where monitoring runs: in the local stack, which sends email only once an SMTP server is set, and in staging.

The SLOs, with their targets and the tests that check them, are defined in section 4.2 of the Product Specification report. Each has a Grafana alert rule:

| SLO | Rule | Alert when |
|---|---|---|
| SLO1, book-and-start latency | `slo1-book-start-latency` | p95 of `POST /api/v1/reservations` and `POST /api/v1/trips` over 5 minutes above 500 ms, for 5 minutes |
| SLO2, API error rate | `slo2-server-error-rate` | server errors (5xx) above 1 % of the requests over 5 minutes, Actuator excluded, for 5 minutes |
| SLO3, telemetry lag | `slo3-telemetry-lag` | p95 of the telemetry lag over 5 minutes above 5 s, for 5 minutes |
| SLO3, telemetry lag | `slo3-telemetry-stopped` | no reading received for 2 minutes (the simulator reports every 5 s), also when none arrived since the backend started, for 1 minute |
| SLO4, availability | `slo4-backend-unavailable` | Prometheus cannot scrape the backend, or its overall health is not UP, for 2 minutes |

### 4.4 Artifacts repository

Container images are stored in the GitHub Container Registry, tagged with the commit SHA and, on promotion, with the iteration tag. Maven artifacts are not published: the deployable unit is the image.

## 5. Continuous testing

### 5.1 Overall testing strategy and test development practice

Most tests are fast developer tests; fewer, slower tests cover acceptance, the UI and performance. Every kind of test has a fixed place in the pipeline:

| Test kind | Tools | Runs |
|---|---|---|
| Unit | JUnit 5, Mockito, AssertJ; Vitest with React Testing Library; pytest | Every push |
| Integration (API, persistence, adapters) | Spring Boot Test with MockMvc, Testcontainers, REST Assured (role matrix), WireMock | Every push, after unit tests |
| Acceptance (BDD) | Cucumber JVM with REST Assured | Every push, with integration tests |
| Contract (simulator messages) | JSON Schema, checked in Java and Python | Every push |
| End-to-end and accessibility | Playwright, axe | Nightly on `main` and `dev`, on demand, and on each iteration tag |
| Load | k6 | Before each tag from I4 |
| Stress and soak | k6 | Before the final tag |

Failing tests fail the job, and the failed job blocks the merge through the required status checks.

**TDD (T6):** business rules (pass validity and activation, pricing, deposit, overtime, booking hold, battery threshold, hub capacity) are developed test first. The failing test is committed before the implementation, and merge commits keep that order visible in the history of `dev` and `main`.

**BDD (T1):** the acceptance criteria of core stories are Gherkin scenarios, written at grooming and automated with Cucumber (section 5.3).

### 5.2 Developer-facing tests (unit, integration, API)

**Unit tests (open box)**

- Required for all business logic: domain classes, domain services and their rules, including boundary values (for example, battery at 19 % and 20 %, trip at 3 h and 3 h 1 min).
- Dependencies are mocked only at module or adapter boundaries; domain objects are used for real.
- Frontend: components with logic and custom hooks, tested with React Testing Library; the API is mocked.
- Simulator: message generation and fault scenarios.

**Integration tests**

- Named `*IT.java` and run by Maven Failsafe in the `verify` phase, separately from unit tests run by Surefire.
- **Persistence:** every repository is covered by a `@DataJpaTest` against PostgreSQL in Testcontainers, never an in-memory database (hotels within `StayRepositoryIT`, reservations within `TripRepositoryIT`). It covers the custom queries, the database constraints (unique keys, checks, foreign keys) and the row locks (`findByIdForUpdate`), which are checked from a second connection with `FOR UPDATE NOWAIT` instead of waiting. `FlywayMigrationsIT` checks that every migration is applied with matching checksums and that the reference data (hotels, base prices) is seeded; Hibernate only validates the schema, so the context starting proves the entities match the tables. Migrations follow the rules in the architecture document (section 6, Migration rules): never edit a merged one, and the pull request that merges second renumbers. `MigrationFilesTest`, a unit test, fails the build before any integration test when a name breaks the rule, two migrations share a version, or one has no SQL.
- **REST API:** controllers with the full Spring context and MockMvc, including the error responses; the `JwtDecoder` is replaced so each test chooses the caller and role. `RoleAccessMatrixIT` (RIA-86) calls every endpoint with a real Keycloak token for each role and checks allowed, 403 and 401, including tokens with edited claims or signed by another key; it fails when an endpoint is missing from its matrix, so every new endpoint must declare its roles there.
- **Simulator adapter:** against Mosquitto in Testcontainers. Telemetry updates the bike's battery (`LowBatteryBookingIT`); unusable telemetry (not JSON, missing fields, battery out of range, older than the last reading or from the future) and telemetry for an unregistered bike change nothing, and the adapter keeps consuming (`UnusableTelemetryIT`). Commands are published by the adapter (`MqttVehicleCommandsIT`) and by a whole trip through the API: starting it sends UNLOCK, the UNLOCKED reading confirms it, and ending it sends LOCK with the hub (`TripCommandsOverMqttIT`). A registered bike is announced retained after the registration commits and again at startup (`VehicleRegistrationAnnouncementIT`), and after every reconnection (`MqttVehicleRegistrationPublisherIT`). Hub, position and lock state from telemetry arrive with RIA-58. The adapter reaches the platform only through the `TelemetryReceiver` port (RIA-61): with MQTT turned off, a reading passed to the port updates the bike's battery and no MQTT adapter starts (`TelemetryReceiverIT`), which is what a replacement simulator's adapter would rely on; ArchUnit rules keep Paho and the simulator's message formats inside the adapter (`TelemetryAdapterBoundaryTests`).
- **Simulator contract:** the MQTT message formats are defined as JSON Schemas in the repository. The simulator's tests validate what it emits. The backend's tests validate the commands it publishes against `command.schema.json`; the adapter checks only the telemetry fields it uses, and validating it against the full `telemetry.schema.json` is RIA-58. A replacement simulator only has to meet the same schemas.
- **API contract (RIA-1107):** the OpenAPI document the backend serves is committed in [`contracts/openapi/riaride-api.json`](../../../contracts/openapi/riaride-api.json). `OpenApiContractIT` fails when the API no longer matches it, so a change to a request or response is seen in the pull request that makes it; after a deliberate change the test rewrites the file with `-Dopenapi.update=true`. The frontend generates its API types from that file with openapi-typescript (`npm run api:types`, into `src/backend/api.gen.ts`), and a CI step fails when the committed types differ from the file. The parsers read only the fields their schema declares and every request body is checked against its schema, so a renamed or removed field fails the frontend's type check instead of breaking a screen. The document marks no field as required or nullable, so the contract catches renamed, removed and retyped fields, not a field that is now sometimes absent.
- **Payment adapter:** against [WireMock](https://wiremock.org/) stubs of the Stripe API, so CI needs no network or Stripe key ([ADR 0008](../../architecture/adr/0008-stripe-test-mode.md)). The stubs cover success and the failures the adapter must classify: transient (network error, 5xx, rate limit) and permanent (card declined, `authentication_required`). stripe-mock was not chosen because it cannot return these failures. The MVP uses no webhooks. Stripe test mode is used in staging and end-to-end tests, which also catch stubs that drift from the real API. ArchUnit rules keep the Stripe SDK and the adapter's classes inside `payments.internal.stripe`, keep the adapter away from the ledger and from the modules that pay, and require the gateway to implement the `PaymentGateway` port (`PaymentAdapterBoundaryTests`, the counterpart of the telemetry rules); a class that imports the SDK anywhere else fails the build.

### 5.3 Acceptance testing

- **Which stories:** every core story, that is, every story of the common MVP core.
- **Who and when:** the developer drafts the Gherkin scenarios with the Product Owner at grooming; the Product Owner approves them before the story enters a sprint.
- **Automation:** Cucumber JVM runs the scenarios against the REST API, with REST Assured, on the application started with Testcontainers. Scenarios are tagged with the story key and the business rules they cover (`@RIA-31 @BR1`).
- **Web UI:** Playwright with TypeScript drives the core use cases in a browser against the Compose stack: register with a stay code, buy a pass, book and start a trip, end it at a hub, open a maintenance ticket, view the KPIs. Most of these tests are plain Playwright specs; they cover the UI path, while Cucumber with REST Assured covers the rules. Each Playwright test mirrors a scenario of the story's feature file (same wording, with its `@BR` tags in the title) or, for a story without one yet, its acceptance criterion in Jira. The tests are black box: they use only the UI, the public API (to arrange data) and the MQTT contract (`contracts/mqtt/`), standing in for the bikes they create, never the application code or the database. A scenario that needs a fixed clock (expiry, overtime, an ended stay) stays in Cucumber. A test that fails on a product defect stays as written, and the defect is a Jira bug linked to the story. All of them are plain Playwright specs, with no Gherkin layer: when the acceptance criterion of a story is only visible in the UI (for example, RIA-119 Switch language), the spec names its scenarios after the criterion, and Gherkin stays with Cucumber against the API. The nightly run covers `dev` as well as `main`, so a regression on `dev` shows the next morning rather than at the end of the iteration.
- **E2E smoke:** five of those tests, tagged `@smoke` (sign up, buy a pass, book a bike, start a trip, end it at a hub), run in [`e2e-smoke.yml`](../../../.github/workflows/e2e-smoke.yml) on every pull request to `main`, that is on the release of `dev`, in a few minutes. Pull requests to `dev` and the regular build are not slowed by it, as the full suite stays nightly, on demand and on each iteration tag. As a required check of `main`, a release that breaks the main guest flow cannot be merged.
- **Xray:** see section 2.3.

### 5.4 Non-functional testing

**Performance (T5, T10).** k6 scripts in the repository test the book-and-start flow, the most critical one for guests:

| Scenario | Load | Thresholds | When |
|---|---|---|---|
| Smoke | 1 virtual user, 1 minute | No errors | Before each load run |
| Load | Ramp to 50 virtual users, 10 minutes | p95 < 500 ms, errors < 1 % | Before each tag from I4 |
| Peak | 15 → 50 → 15 virtual users, 9 minutes | p95 < 500 ms, errors < 1 % | Before each tag from I4 |
| Stress | Ramp until failure | Find the breaking point; recovery after load | Before the final tag |
| Soak | 30 virtual users, 1 hour | Stable latency and memory | Before the final tag |

A threshold miss fails the k6 run. Results are kept as workflow artifacts and summarized here. The script is [`load/book-and-start.js`](../../../load/book-and-start.js) ([`load/README.md`](../../../load/README.md)). The latency thresholds apply to the book and the start requests (`endpoint` tag), and the error threshold to the whole trip flow, where only 5xx answers and network errors count (SLO2). The checks of each cycle (book, start, unlock confirmed, end) are reported, not a threshold, since the SLOs set none: a cycle that a business rejection breaks fails a check even though no request failed, so each recorded run states its check rate. Only the smoke run, which gates the main one, requires every check to pass. The peak scenario is the high-season morning surge: 15 virtual users on an ordinary morning, 50 when the hotels are full and guests leave after breakfast, then back to 15.

**Workload model.** The load must stress the service, not the business rules: with about forty e-bikes and one bike per pass, fifty users booking at once would mostly get legitimate rejections, counted as errors. The k6 runs therefore use:

- a dedicated `loadtest` seed with enough guests, passes, hubs and available vehicles for every virtual user to book its own vehicle;
- one guest and pass per virtual user, logged in during setup; each virtual user refreshes its access token with the refresh token before it expires (Keycloak's default lifespan is 5 minutes, shorter than the load and soak runs), and token requests carry their own tag, so the thresholds apply only to the trip flow;
- a cycle of book, start, end, with a think time of a few seconds, so each vehicle returns to a hub and can be booked again;
- a database reset from the seed before each run, so runs are comparable.

The seed is [`infra/loadtest/`](../../../infra/loadtest/): 50 guests, stays, stay passes and bikes on five hubs of their own (tourist spots, so the trips stay out of the hotel KPIs), checked by `LoadtestSeedIT`. The simulator raises no random faults while the data is seeded, since a bike out of service would take its virtual user out of the run. The [`Load`](../../../.github/workflows/load.yml) workflow resets it on the VM before the run and removes it afterwards in a cleanup job that always runs, so the loadtest hubs, bikes and guests never stay on staging's dashboards; the workflow waits for a staging deploy in progress and holds the next one back. Deployed realms have no client that allows the password grant, so k6 logs in as the SPA does, with the authorization code flow and PKCE on `riaride-spa` through Keycloak's login page; no realm setting is added for the test.

The 50 virtual users stand for a peak above the expected demand of three hotels, to leave margin. The runs target staging from a GitHub-hosted runner, so the load generator does not share the VM with the system under test. If staging does not accept connections from outside the university (open risk in architecture section 13), k6 runs from the self-hosted runner or another host inside the network instead, and the results say so, since a generator on the same VM competes with the system for resources. The workflow's `generator` input chooses `github-hosted` or `vm`, and the artifact's `run-info.txt` records it.

**Check of the technical metrics (T5, RIA-123).** [`load/api-metrics.js`](../../../load/api-metrics.js) loads the public `GET /api/v1/pass-prices` at 50 virtual users for 3 minutes, and the p95 latency, error rate and telemetry lag of the backend's meters (the source of the hotel backoffice metrics page) and of the Grafana dashboard are compared with k6's own numbers. The [record of the run of 10 December](../../../load/results/RIA-123-metrics-match.md) passed every criterion as applied to the backend meters (the backoffice page itself was not read; a browser check is pending): p95 of 4.9 ms on the meters and in Grafana against 5.9 ms in k6, no errors anywhere, and a request count equal to k6's. The latencies were a few milliseconds with no errors, so the run says little about the percentile window or the counting of errors (`PrometheusMetricsIT` covers the counting). The endpoint is not book-and-start, so T5 stays partly evidenced until a staging run of `book-and-start.js` is recorded and the comparison is repeated during it.

**Accessibility (T8).** axe runs inside the Playwright suite on the core pages in both languages, with zero `serious` or `critical` violations allowed.

**Lighthouse on the guest pages.** Guests use the app on their phones, so [Lighthouse](https://developer.chrome.com/docs/lighthouse) measures the guest pages with its mobile settings: a mid-range phone on a slow 4G network. It runs on the landing page, the login page (Keycloak's, drawn with the app's components), the guest home (the bikes at each hub and the card of the guest's pass) and the trips page ([RIA-1117](https://riaride.atlassian.net/browse/RIA-1117)). It measures the production image in the Compose stack, served by nginx, after a real login, not the demo mode: a production build is always live, because demo mode lets anyone in with any role. Each page is measured as a first visit, with the HTTP cache cleared.

- **Budgets:** accessibility ≥ 95 and performance ≥ 80 on each page. Best practices and SEO are reported, not checked. A second accessibility score, from rules other than axe's, catches what one tool misses.
- **When:** in the E2E workflow ([`e2e.yml`](../../../.github/workflows/e2e.yml)), after the Playwright tests, against the same stack, so nightly, on demand and on each iteration tag, never on every build. A missed budget shows as an error on the run without failing the job, which stands for the Playwright tests.
- **Report:** the HTML report of each page and a summary table, in the run's `lighthouse-report` artifact and on the run's summary page. The script and its budgets are in [`e2e/lighthouse/run.ts`](../../../e2e/lighthouse/run.ts).
- **Results:** the first runs missed the performance budget on three pages (landing 78, login 67, guest home 77; the trips page scored 100): the 840 KB JavaScript bundle was sent uncompressed, and Keycloak's login page downloaded the whole app with it. nginx now compresses text responses (840 KB to 250 KB), and the app is loaded only outside Keycloak, so the login page downloads only React, i18n and the theme. After both, every page meets both budgets ([run on f65c042](https://github.com/TQS-RiaRide/RIARide/actions/runs/48616706802)):

  | Page | Performance | Accessibility | Best practices | SEO |
  |---|---|---|---|---|
  | Landing page | 90 | 100 | 100 | 82 |
  | Login | 100 | 100 | 100 | 50 |
  | Find bikes and my pass | 88 | 100 | 96 | 82 |
  | Trips | 100 | 100 | 96 | 82 |

### 5.5 Other test techniques

**Pairwise testing (T7).** Where several inputs interact, PICT generates the combinations: for example, pass type × pass state at trip start × expiry during the trip × check-out during the trip × trip duration around the 3 h limit. The PICT models are kept in the repository, and their output feeds JUnit parameterized tests.

- **Constraints:** the models declare impossible combinations with PICT constraints (for example, a pass never outlasts the stay), so no generated case tests a state the domain cannot reach.
- **Expected results:** each generated row needs its expected charge and outcome. These are worked out from the business rules, by hand or by the model's own generator script (`generate.sh`, plain arithmetic that shares no code with the system), and stored next to the generated rows, reviewed by the Product Owner; the test never computes them with the code under test.

**Evidence (I4, reworked in I5).** [RIA-128](https://riaride.atlassian.net/browse/RIA-128) applies it to the overtime calculation (BR7 to BR9), in [`backend/src/test/resources/pict/`](../../../backend/src/test/resources/pict/README.md). Every factor of the model can change the result of `OvertimePolicy`: the maximum trip duration (2 h or 3 h, since a hotel can change it, RIA-96), the grace period (none, as the Product Owner set, or 10 min), the pass expiry and the trip length (around the two maximums, the grace and the 15-minute block boundaries). PICT generates 22 cases, against 84 for the full product, and `OvertimePairwiseTest` runs each one against `OvertimePolicy`. The first model also had the pass type as a factor, but the rule only sees when the pass expires, so that factor never reached the code; [RIA-1108](https://riaride.atlassian.net/browse/RIA-1108) replaced it with the two factors above. The end of the stay is not a factor either: a pass never outlasts the stay (BR2), so it is never the earliest limit on its own, and a model that varied it changed no result. The test gives it the pass expiry, and `OvertimePolicyTest` covers a stay that ends first (BR9). The expected results come from `generate.sh`, which follows the same reading of the rules as the code, so the Product Owner checks rows by hand against the rules; the pull request lists them. The test is linked in Xray to the overtime story, [RIA-88](https://riaride.atlassian.net/browse/RIA-88), because Xray rejects a report that names a task.

A second model covers the lifetime of a pass (BR1, BR2, BR4): the pass type, when the stay ends (around 24 h and 72 h from the first trip), whether the first trip happened, and when the pass is looked at (a minute before, at and a minute after its end). PICT generates 21 cases, against 126 for the full product, and `PassLifetimePairwiseTest` checks each one for the expiry, whether the pass is usable and whether it closes. `generate-pass-lifetime.sh` works the expected results out from the rules, not from `Pass`. Pairs alone do not reach the 72 h limit of a three-day pass, because the end is decided by the type, the end of the stay and the first trip together; two seeded rows (a used three-day pass whose stay ends at 4321 and at 12000 minutes) cover it, and order 3 on those three factors would give the full 126. To check that the model reaches the code, four real mutants were applied by hand (dropping the stay limit on the expiry, ignoring the stay end of an unused pass, letting a pass be used at its end instant, and a 72 h limit of 1000 h) and each made the test fail; a mutant that moved the stay limit by one second survived, which a model in minutes cannot tell apart, so the boundary stays covered by `PassExpiryTest`.

A third model covers who may start a trip now (BR1, BR6, BR11, BR12): the active stay, the usable pass, a trip already in progress, the pass's booking (none, live, expired, on another bike, bike no longer reserved) and the battery (19, 20 and 100 %). PICT generates 19 cases with a seed of 12 rows, because the early refusals (no stay, no pass, a trip in progress) hide the later branches in pairs: the seed shows a guest who may ride with every booking and a battery on each side of 20 %. `StartTripEligibilityPairwiseTest` runs each case against `StartTripService`, with the expected outcome worked out from the rules by `generate-start-eligibility.sh`. A mutant that skipped the check for a hold on another bike made two cases fail.

**Property-based testing.** The example-based unit tests pick the boundaries of a rule. Property-based tests with [jqwik](https://jqwik.net/) state what must hold for every input, and check it on 1,000 generated cases per property. When a case fails, jqwik shrinks it to the smallest one that still fails. They run in Surefire with the other unit tests ([RIA-1114](https://riaride.atlassian.net/browse/RIA-1114)).

- [`OvertimePolicyPropertiesTest`](../../../backend/src/test/java/com/riaride/trips/internal/domain/OvertimePolicyPropertiesTest.java) (BR7 to BR9) uses any policy the domain accepts, and a pass expiry and end of stay anywhere around the trip. It checks that overtime:
  - is never negative;
  - costs the blocks times the price per block;
  - never has fewer blocks when the same trip ends later;
  - is charged exactly when the trip ends after the earliest limit plus the grace period;
  - is the fewest 15-minute blocks that cover the time charged.

  Times are generated to the second, and the expected start of overtime is worked out in the test, not by `OvertimePolicy`. With the rounding up to a started block removed from `OvertimePolicy`, two of the five properties fail; so do two when the end of the stay is left out of the earliest limit.
- [`HubCapacityPropertiesTest`](../../../backend/src/test/java/com/riaride/fleet/internal/application/HubCapacityPropertiesTest.java) (BR10) covers any capacity, any number of bikes already docked and any number of trips ending there in turn. The hub takes bikes until it is full, never more than its capacity, and every later bike is refused and stays in use. Two ends at the same moment are still checked against PostgreSQL in `EndTripApiIT`.

The Xray JUnit extensions report only JUnit Jupiter tests, so the jqwik properties appear in the Surefire reports but not in Xray.

jqwik stays on 1.9: from 1.10 its licence forbids use by AI coding agents, which this team uses (section 6), and the engine prints instructions aimed at agents into every test run. Dependabot ignores 1.10 and later.

**GBFS contract test (T9).** The platform publishes its network as a public [GBFS v3.0](https://github.com/MobilityData/gbfs/blob/v3.0/gbfs.md) feed under `/api/v1/gbfs/` (RIA-1116): `gbfs.json`, `system_information`, `vehicle_types`, `station_information` and `station_status`. `GbfsFeedIT` validates every file against the official GBFS v3.0 JSON schemas of [MobilityData/gbfs-json-schema](https://github.com/MobilityData/gbfs-json-schema), kept unchanged in `backend/src/test/resources/gbfs/v3.0/`, follows every link of `gbfs.json`, and checks that the counts match the business rules: a bike is available only if a guest could book it now (BR12), the other docked bikes are disabled, and a full hub takes no bike back (BR10).

**Mutation testing.** Coverage shows that a line ran, not that a test would notice it change. Section 6.7 warns that AI-written tests can reach the coverage threshold with weak assertions, so [PIT](https://pitest.org/) measures how strong the assertions are. PIT changes the code one small edit at a time (a mutant: a flipped condition, a removed call, a changed return value) and runs the unit tests against each mutant. A mutant the tests fail on is killed; one they still pass is a gap.

PIT runs in the backend CI job, after the integration tests, and **fails the build when fewer than 90 % of the mutants are killed** (`mutationThreshold` in the `mutation` profile of `backend/pom.xml`; the score was 94 % when the gate was set, 91 % in the weakest module). The threshold is never lowered to make a build pass. It also runs locally: `./mvnw -Pmutation test-compile org.pitest:pitest-maven:mutationCoverage` from `backend/` ([RIA-1113](https://riaride.atlassian.net/browse/RIA-1113)). It mutates the domain and application code of the trips, passes and maintenance modules, takes about 30 seconds, and writes its report to `backend/target/pit-reports/`. It runs only the unit tests, so code that only integration tests check counts as not covered.

Results on 14 December 2026, with `dev` merged in (the unit tests kill every mutant of the passes module; the 4 survivors are in code added by other stories, listed below):

| Module | Mutants killed | Mutation score | Test strength (killed among mutants that tests reach) |
|---|---|---|---|
| trips | 262 / 263 | 99.6 % | 100 % |
| passes | 221 / 221 | 100 % | 100 % |
| maintenance | 98 / 101 | 97 % | 99 % |

The survivors, to be killed by tests of their own stories: the `<` boundary of `MaintenanceTicket.validResolutionNote` (line 201), the empty-list return of `TicketViews.closedTickets` and `closedTicketsOf` (lines 61 and 67), and `TripStatisticsService.startedTripsAround` (line 37, not covered by any unit test). The whole run kills 581 of 585 (99 %), test strength 99 %, above both thresholds.

One mutant counts as killed because it made the tests time out (an endless loop), which PIT also counts as detected. Both runs start from `./mvnw clean`, with `dev` merged in: an earlier run that reused compiled classes counted mutants of code since removed.

**How the gaps were closed.** The run on 10 December killed 504 of 539 mutants (94 %); 35 were left, 6 that the tests ran without noticing the change and 29 that the unit tests never reached. Each one became a test that states the behaviour:

- **Boundaries.** A refund of 0 cents is valid (the unpaid overtime took the whole deposit) and a negative one is refused; this killed the `<` to `<=` mutant that had been accepted as unreachable.
- **Persistence state.** A pass, quote, rule, reservation, trip or ticket is new until it is stored or loaded (`isNew`, which tells Spring Data to insert or update); the earlier note that only integration tests exercise it was wrong, since the domain test can call `markNotNew()`.
- **Error paths.** A recorded purchase without its pass, an ended trip that no longer exists, a missing pass at settlement and a reservation that has gone when its lock is taken each fail loudly or are skipped, with a test for each. A purchase whose release of the reservation also fails keeps the original error, with the release failure attached.
- **Races.** A pass that is not pending under the purchase key is not charged as if it were a retry: the guest holds an open pass, so the purchase is refused before the gateway is called; a deposit that a concurrent run has settled is not withheld again.
- **Read services.** `TicketViews` (one call to the fleet per list, none when the list is empty), `RepairHistoryService`, `TripStatisticsService` and `PassBook` have unit tests, so the KPI and purchase code no longer depends on integration tests alone.
- **A log that must stay silent.** A trip still in use makes the deposit job wait without logging an error; the mutant that returned `null` there had only changed the log, because the job's own error handling caught the failure.

The gate is set at 90 %, below this score, so that code only integration tests exercise does not block a merge by itself; it is not lowered to make a build pass.

**Agent-written code (AI5).** The maintenance module holds the code an implementer agent wrote for RIA-93. `AssignTechnicianService`, which its unit tests cover, kills all 5 of its mutants. `TicketViews`, which the agent started and people extended in #157 and #174, had no unit test until 12 December, so PIT did not reach any of its mutants; it now has one, and kills all of them. Before 12 December the human-written rest of the module scored 98 %; the whole module now scores 100 %. With one agent-generated story, this compares too little code to say that agent-written tests are weaker or stronger; it shows that both kinds reach the same mutation score where they have unit tests.

**Proof that the gates block.** A gate only counts if a bad change is stopped by it. On 13 December three pull requests with a deliberate defect were opened, each against one gate, and closed without merging once the run showed the block:

| Gate | Defect | Pull request | Result |
|---|---|---|---|
| Unit tests | `>=` changed to `>` in the BR12 battery check, so a bike at exactly the minimum cannot be booked | [#249](https://github.com/TQS-RiaRide/RIARide/pull/249) | Existing boundary tests failed in `Unit tests`; `CI result` red |
| SonarQube quality gate on new code | 13 lines of new logic with no test | [#250](https://github.com/TQS-RiaRide/RIARide/pull/250) | Quality gate failed on coverage; `CI result` red |
| Mutation testing (PIT) | New code run by a test that asserts nothing, so every line is covered and few mutants die | [#251](https://github.com/TQS-RiaRide/RIARide/pull/251) | `Test strength score of 86 is below threshold of 95` in `Mutation tests (PIT)`; `CI result` red |

The third pull request has the branch of the PIT gate as its base, because the gate was not on `dev` yet when it was opened.

### 5.6 Exploratory testing

From I3, each member runs one 60-minute session per iteration, guided by a written charter (for example, "explore trip end when the hub is full, to find wrong charges"). At least one session per iteration uses the guest flow with the keyboard only (section 3.4). Notes are kept in the story or a Jira task. Each defect found becomes a Jira bug, and each gap in the automated tests becomes a new test.

- **Charters:** written from the [charter template](../../exploratory-testing/charter-template.md), with a mission in the form *Explore <target> with <resources> to discover <information>*. At iteration planning the QA Engineer proposes one charter per member, aimed at the riskiest areas: stories with time or money rules, the simulator and Stripe adapters, concurrent changes to bikes and trips, roles, and the web UI in both languages.
- **Session notes:** posted as a comment on the iteration's Jira task with the template's session sheet; the debrief (bugs, new tests, questions) is recorded in the charter file.
- **Process and charters:** [`docs/exploratory-testing/`](../../exploratory-testing/README.md).

**Evidence (I3).** Task [RIA-142](https://riaride.atlassian.net/browse/RIA-142) holds the [I3 charters](../../exploratory-testing/README.md#i3) and the session notes. Inês's session on pass expiry and overtime ([debrief](../../exploratory-testing/charters/i3-ines-pass-expiry-and-overtime.md)) found two bugs, each fixed with a test that fails before the fix: [RIA-190](https://riaride.atlassian.net/browse/RIA-190), the simulator rejected every unlock command ([PR #103](https://github.com/TQS-RiaRide/RIARide/pull/103)), and [RIA-191](https://riaride.atlassian.net/browse/RIA-191), a Stripe authentication failure shown to the guest as a declined card ([PR #104](https://github.com/TQS-RiaRide/RIARide/pull/104)). It also raised a question the Product Owner answered: a trip refused for lack of a valid pass answers 409, not 403. On 14 December an agent also ran Tomás's I3 charter on roles and the bike lifecycle through the API: no defect, three questions for the Product Owner ([debrief](../../exploratory-testing/charters/i3-tomas-roles-and-bike-lifecycle.md)).

**I4 and I5.** The [I4 charters](../../exploratory-testing/README.md#i4) and the [I5 charters](../../exploratory-testing/README.md#i5) are written, but not every member ran a session, and those that were run were shorter than 60 minutes, so the practice of one session per member per iteration was not met in I4 and I5:

- **Run by the member:** Maria's I4 charter on faults, tickets and the SLA, on 19 December (42 minutes; Claude prepared the commands and wrote the notes from her output). It found three MEDIUM bugs and one LOW bug, [RIA-3831](https://riaride.atlassian.net/browse/RIA-3831) to [RIA-3834](https://riaride.atlassian.net/browse/RIA-3834) ([debrief](../../exploratory-testing/charters/i4-maria-faults-tickets-and-sla.md)).
- **Run by the member, shorter than 60 minutes:** Maria's I5 charter, the iteration's keyboard-only guest session, on 19 December (31 minutes; Claude proposed the directions and wrote the notes, she ran every step). It found one MEDIUM bug, a trip end refused in silence when the hub fills ([RIA-3880](https://riaride.atlassian.net/browse/RIA-3880)), and three LOW ones, [RIA-3881](https://riaride.atlassian.net/browse/RIA-3881) to [RIA-3883](https://riaride.atlassian.net/browse/RIA-3883) ([debrief](../../exploratory-testing/charters/i5-maria-keyboard-only-routes-and-full-hubs.md)). Martim's I5 charter on staging, on 20 December (about 15 minutes, AI-assisted via Playwright MCP). It found one HIGH demo risk ([RIA-4129](https://riaride.atlassian.net/browse/RIA-4129)), one MEDIUM bug ([RIA-4130](https://riaride.atlassian.net/browse/RIA-4130)), and three LOW display/header findings ([debrief](../../exploratory-testing/charters/i5-martim-a-whole-stay-on-staging.md)).
- **No session at all:** Tomás's I5 charter.
- **Agent runs only, which do not replace the member's session:** Inês's and Tomás's I4 charters, and Martim's I4 charter on the guest's pass, trips and charges, run on 21 December without VoiceOver (demo mode, code and API; [debrief](../../exploratory-testing/charters/i4-martim-guest-money-with-a-screen-reader.md)). It found one MEDIUM and four LOW display problems, all fixed with tests that failed before. Inês's I5 charter had an agent run and two shorter sessions she conducted with AI.
- **I3:** Maria's and Tomás's sessions were also agent runs only, and the VoiceOver part of Martim's was not run.

What the agent runs found is in their debriefs. On 14 December Claude ran two charters in Playwright on the same Compose stack: [booking with the keyboard only in Portuguese](../../exploratory-testing/charters/i4-tomas-keyboard-only-booking-in-portuguese.md) and [routes and a full hub at 200 % zoom](../../exploratory-testing/charters/i5-maria-keyboard-only-routes-and-full-hubs.md). They found radio and tab lists without arrow-key support and a silent end-of-trip dialog when a hub fills, to be opened as bugs by the team. The I5 charters go to the stories finished this iteration, each explored by a member who did not write it: the bike state from telemetry (RIA-58), suggested routes and a full hub with the keyboard only (RIA-115, RIA-116, BR10; the iteration's keyboard-only session), a whole stay on the deployed staging environment, and account administration while users are logged in (RIA-113).

## 6. AI and agents in quality engineering

### 6.1 Team policy for the use of AI

The team uses AI assistants and agents on purpose, for production code, tests, documentation and reviews. A human is accountable for every change, whoever or whatever wrote it.

**Do**

- Use AI to draft code, tests and documentation, then read and understand all of it before committing. You must be able to explain any line you merge.
- Give agents the repository instructions ([`CLAUDE.md`](../../../CLAUDE.md)), so their output follows this manual.
- Declare AI use in every pull request: the AI label (section 6.2) and the template checkbox.
- Treat AI review findings as suggestions: decide on each one and record the decision with a reason.
- Report AI mistakes you catch (wrong code, invented APIs, weak tests) in the pull request, so they feed the critical analysis (section 6.7).

**Don't**

- Never let an agent merge, approve a pull request or push to `dev` or `main`.
- Never give AI services secrets, credentials, tokens or personal data. Use synthetic data only.
- Never weaken or delete a test, or lower a quality gate threshold, to make AI-generated code pass.
- Never merge generated code that nobody on the team has reviewed line by line.
- Never let an agent move a Jira story to *Done*, mark a SonarQube security hotspot as reviewed, accept or close an issue as *won't fix*, or change the quality gate, the quality profile or the coverage exclusions (section 6.4).

**Advice for a newcomer:** ask the agent for small, reviewable changes tied to one story; ask it to write the test first for business rules; and check every library call it suggests against the official documentation.

### 6.2 Declaration of AI use

Each pull request declares its own AI use with exactly one label: `ai:none`, `ai:assisted` (AI helped, a person wrote and checked the change) or `ai:generated` (an agent produced the change from a specification, section 6.5). The `Exactly one AI label` check ([`ai-label.yml`](../../../.github/workflows/ai-label.yml)) is required on `dev` and `main`, so a pull request without a valid label cannot be merged. The labels are counted for the critical analysis (section 6.7).

The tools themselves are declared once for the whole project, updated as tools are added.

| Tool or agent (and model) | Member | Used for | How the output was verified |
|---|---|---|---|
| Claude Code (Claude Opus) | All | Drafting the architecture proposal, ADRs, report sections (including Product Specification sections 1 and 2, RIA-16) and this manual; setting up the CI and AI review workflows; the frontend walking skeleton (RIA-13); production code and tests (RIA-50, RIA-51, RIA-68) | Reviewed and edited by the author, then reviewed in a pull request by another member; code is also checked by its tests, CI and the quality gate |
| Claude Code GitHub Action (`anthropics/claude-code-action`) | All | Advisory review of non-draft pull requests (practice AI3) | Each finding accepted or rejected by the author, and checked by the human reviewer |
| Atlassian Rovo MCP server, used from Claude Code | All | Reading stories, acceptance criteria and Xray Tests from Jira; commenting on stories (section 6.4) | Comments are read by the story's owner; status changes to *Done* stay with the Product Owner |
| Claude (claude.ai, Claude Opus) | Maria Mané | Fleet simulator and MQTT contracts (RIA-60), frontend translation structure (RIA-74), register a bike (RIA-57), find available bikes (RIA-53), book a bike in advance (RIA-90), rules of use (RIA-96), the data model and migration rules (RIA-101), the I2 and I3 report updates and PDFs (RIA-17, RIA-75, RIA-110, RIA-112); in I4 and I5, the pass view (RIA-117), the demo data (RIA-124), the axe checks of the log-in and booking pages (RIA-129), the agent-run exploratory session and the notes of Maria's I4 session (RIA-142), settling pass purchases left pending (RIA-174), the GBFS feed (RIA-1116), the I4 report updates (RIA-131) and the Jira hygiene pass (RIA-1122); and summaries of pull request reviews | Builds, unit and integration tests run locally before each commit; review in each pull request, with the AI review findings recorded |
| SonarQube MCP server and `sonar-*` skills, used from Claude Code | All | Reading the quality gate, issues, coverage gaps and duplications of a pull request; proposing fixes (section 6.4) | Each fix goes through the normal pull request review; the gate is re-run by CI |

*Each member adds the tools they use. All four members use the tools above; a tool used by only some members names them in the* Member *column.*

### 6.3 Agent instructions and coordination

**Instructions.** The agent instructions are versioned in the repository: [`AGENTS.md`](../../../AGENTS.md) points to [`CLAUDE.md`](../../../CLAUDE.md), which covers the domain, the architecture constraints, the Git and Jira rules, the code style, the definition of done, the expected tests, the quality and CI rules and the AI rules. It also lists the backend and frontend build and test commands (the simulator commands were added with RIA-60) and the limits of section 6.4 on what agents may do in Jira and SonarQube.

The QA Engineer maintains them. A pull request that changes a practice in this manual must update `CLAUDE.md` in the same pull request; the review checklist (section 3.2) checks it.

**Coordination (AI6).** Agent-generated stories use three agents with separate roles, defined as `test-author.md`, `implementer.md` and `reviewer.md` in `.claude/agents/` (added in RIA-73 and first used for RIA-56), with a human checkpoint after each handoff. Each definition lists the tools the agent may use, including its Jira and SonarQube access:

| Step | Agent | Input | Output | Human checkpoint |
|---|---|---|---|---|
| 1 | Test author | Approved Gherkin scenarios or OpenSpec proposal, read from the Jira story | Step definitions, unit tests and integration tests that fail | Developer checks that the tests express the criteria, then commits them |
| 2 | Implementer | Failing tests; SonarQube issues and coverage gaps on the branch | Implementation that makes them pass, without changing the tests | Developer reviews the diff and runs CI |
| 3 | Reviewer | Pull request diff, quality gate status | Review findings | Developer records findings; another member approves |

The implementer must not edit the tests written in step 1; any needed change goes back to step 1.

**Recorded deviation (RIA-1142).** [PR #206](https://github.com/TQS-RiaRide/RIARide/pull/206) (`ai:generated`) did not follow the human checkpoint between steps 1 and 2: one agent run wrote the failing tests and then the implementation, with no developer check of the tests in between. The pull request is not counted as one of the two agent-generated stories of AI4 (section 6.5); the deviation goes into the critical AI analysis.

**How the roles are enforced.** The developer commits each agent step with a trailer naming the agent (`Agent: test-author` or `Agent: implementer`). On a pull request labelled `ai:generated`, the [`Agent boundaries`](../../../.github/workflows/agent-boundaries.yml) check fails when an implementer commit touches `backend/src/test/` or a test-author commit touches `backend/src/main/`. The reviewer agent's tools allow only read-only commands, so it cannot comment, approve, merge or push. The agents need the claude.ai Atlassian connector for Jira; without it, the test author stops instead of guessing the criteria.

### 6.4 Agent integration with Jira and SonarQube

Agents work from the same sources as people: the story in Jira and the analysis in SonarQube. Each member connects Claude Code to them with their own account, so an agent can do only what that member could do, and every action is logged under the member's name.

| Integration | How | What the agent may do | What stays human |
|---|---|---|---|
| Jira (project `RIA`) and Xray | Atlassian Rovo MCP server, authorized by each member with OAuth | Read a story, its acceptance criteria, linked Gherkin and Xray Tests before writing code or tests; search the backlog with JQL; comment on the story with the pull request link and a summary; move it from *To do* to *In progress* or *In review* | Creating or splitting stories, estimates, sprint planning, accepting a story (*Done*), and approving Gherkin scenarios (Product Owner) |
| SonarQube Cloud | SonarQube MCP server and the `sonar-*` skills, with a personal token of the member, kept in the local configuration, never in the repository or a prompt | Read the quality gate status and its conditions for a branch or pull request; list new issues, coverage gaps and duplications; explain a rule; propose a fix for an issue in code | Marking a security hotspot as reviewed, accepting an issue or closing it as *false positive* or *won't fix*, and changing the quality gate, quality profile or coverage exclusions |

How they fit the workflow:

- **Before coding**, the agent reads the story from Jira instead of a copy pasted into the prompt, so the tests follow the acceptance criteria approved by the Product Owner. Gherkin scenarios stay in the repository (section 2.3); the agent never edits them in Jira.
- **While coding**, when the quality gate fails on a pull request, the agent lists the new issues and uncovered lines and proposes fixes. The fix is a commit like any other, and CI runs the gate again: the agent cannot make the gate pass by changing it.
- **At review**, the reviewer agent (section 6.3) reads the gate status through the pull request's checks (`gh pr checks`), with the diff, and the human reviewer still reviews every hotspot (review checklist, section 3.2).
- **Data:** stories and code are synthetic and fictional (section 3.1), so sending them to the AI service exposes no personal data. Tokens are never pasted into prompts or committed.

*Evidence: comments written by an agent (Claude, working for Maria Mané) that link the pull request and move the item to* In review, *for example on [RIA-174](https://riaride.atlassian.net/browse/RIA-174) (PR #192) and [RIA-1116](https://riaride.atlassian.net/browse/RIA-1116) (PR #193). No pull request has yet needed an agent to fix a SonarQube issue that failed the gate.*

### 6.5 Specification-driven generation

Two stories, chosen by the Product Owner from the core stories, are generated by agents from their specification and delivered as pull requests:

- **Story 1 (I2):** RIA-56 Register a hub, from its approved Gherkin scenarios ([`RIA-56-register-hub.feature`](../../../backend/src/test/resources/features/RIA-56-register-hub.feature)), through the agent flow of section 6.3: [PR #35](https://github.com/TQS-RiaRide/RIARide/pull/35), with its human review and follow-up fixes in [PR #43](https://github.com/TQS-RiaRide/RIARide/pull/43).
- **Story 2 (I3):** RIA-93 Assign a ticket to a technician, from an [OpenSpec](https://github.com/Fission-AI/OpenSpec) change proposal reviewed by the team before generation ([`openspec/changes/ria-93-assign-ticket-to-technician/`](../../../openspec/changes/ria-93-assign-ticket-to-technician/)), through the agent flow of section 6.3: [PR #98](https://github.com/TQS-RiaRide/RIARide/pull/98).

For each, this section links the specification, the agent's pull request and its human review, and records what had to be corrected and why.

#### Story 1: Register a hub (RIA-56)

What the human review of [PR #35](https://github.com/TQS-RiaRide/RIARide/pull/35) (`ai:generated`) had to correct, summarized from the full record in [RIA-168](https://riaride.atlassian.net/browse/RIA-168):

| Step | What happened | Correction |
|---|---|---|
| Before generation | The feature file used `/api/hubs` | Changed to `/api/v1/hubs` to match the architecture, before any agent ran |
| Checkpoint 1 (test author) | The tests were correct, but the agent found 6 gaps in the specification that it could not decide | The Product Owner settled 7 points: a duplicate name gets 409; OPERATOR and ADMIN may register a hub; names are at most 120 characters, compared exactly and trimmed; the hotel is identified by its name; the story has no GET endpoint. The test author updated the tests twice, and a person fixed the feature file layout once |
| Checkpoint 2 (implementer) | No test was changed (empty `git diff` on the tests); the build was green | Two decisions outside the specification were accepted: fractions are refused in whole-number fields across the API, and names cannot contain control characters |
| Checkpoint 3 (reviewer agent) | 8 findings: 0 HIGH, 2 MEDIUM, 6 LOW | 6 accepted. 3 needed code fixes, made through another test author → implementer round: the wrong error reason for a tourist spot with an unknown hotel, Unicode control and format characters accepted in the hub name, and the same for the `hotel` field (added by the Product Owner). 1 was a missing test for the duplicate-name race; the code was already right. 2 were documentation only. 2 rejected: a `Location` header pointing to a GET that does not exist yet, and `created_at` using the database clock. The missing `ai:*` label was also added |

The record shows three things. No HIGH defect reached the pull request. Most of the human effort went into business decisions the specification left open, plus 3 small robustness fixes. The agents never changed tests they did not own. One lesson for story 2: settle the open business questions before generation, not at the first checkpoint. The same ASCII-only control-character check was then found in the guest name (RIA-50) and logged as a follow-up.

#### Story 2: Assign a ticket to a technician (RIA-93)

What the reviews of the proposal and of [PR #98](https://github.com/TQS-RiaRide/RIARide/pull/98) (`ai:generated`) had to correct, summarized from the full record in [RIA-109](https://riaride.atlassian.net/browse/RIA-109) and the pull request's AI review findings table:

| Step | What happened | Correction |
|---|---|---|
| Before generation (proposal review) | The team reviewed the proposal, with 12 findings from one review and the same points from a second: 5 MEDIUM, 7 LOW | 11 accepted and 1 rejected (a route collision that Spring MVC does not have). The specification gained the order of errors, the user id format (a canonical UUID checked before any Keycloak call), effective roles, and the `@wip` tag for a rule that needs RIA-94. Two became Product Owner decisions: a disabled technician is refused, and assigning the technician a ticket already has keeps its assignment time |
| Checkpoint 1 (test author) | Failing tests and the feature file; the agent listed 5 open points | The Product Owner settled 4: the response has RIA-92's ticket fields plus the assignment, a ticket id that is not a UUID gets 400, a technician id with spaces is refused, and the closed-ticket test moves to RIA-94. The test author added the tests for them |
| Checkpoint 2 (implementer) | No test was changed (empty `git diff` on the tests); the build was green | Decisions outside the specification were accepted: a read-only `fleet` query for the bike's state, and a database constraint that technician and assignment time are set together |
| Checkpoint 3 (reviewer agent) | 9 findings: 0 HIGH, 3 MEDIUM, 6 LOW | 8 accepted, 1 rejected. 5 were test gaps that a wrong implementation could pass: no proof of the row lock, of roles being read again on every check, of the new constraint, and of an exact role match. 3 needed code fixes: no timeouts on the Keycloak Admin API clients (guest sign-up had the same gap), the Keycloak response kept as the exception's cause, and a query that could not use its partial index. 1 was a comment. In round 2 the implementer **stopped** instead of working around a contradiction between the new timeout test and the existing mock-server tests; the fix went back to the test author, as the flow requires |
| Human approval | Approved with 5 suggestions, none blocking: 1 MEDIUM, 4 LOW | All deferred to a follow-up: the timeouts bound each call rather than each check, plus small clean-ups and a product question for RIA-94 |

Compared with story 1, settling the business questions before generation moved the Product Owner's work from checkpoint 1 to the proposal review: checkpoint 1 needed 4 decisions instead of 7, and none changed what the story does. The reviewer agent was more useful here than in story 1: most of its findings were tests that could not catch a wrong implementation, which the earlier steps had missed. Again, no HIGH defect reached the pull request, and the agents never changed tests they did not own.

### 6.6 Agents in the CI pipeline

- **AI review (AI3):** [`ai-review.yml`](../../../.github/workflows/ai-review.yml) reviews non-draft pull requests from this repository when they are opened, reopened or marked ready for review. It skips Dependabot and fork pull requests, and it does not run on each push; a new review is requested by re-running the job.
- **PR summary (AI7):** [`ai-pr-summary.yml`](../../../.github/workflows/ai-pr-summary.yml) posts one comment, headed *AI PR summary*, when a non-draft pull request from this repository is opened or marked ready for review: what changes by module, the risk (Low, Medium or High, raised for migrations, security configuration, concurrency, public API or MQTT contract changes, payments and CI files), where to look first, and the tests added. It describes and does not review: findings are the AI review's.
- **Failure triage (AI7):** [`ai-failure-triage.yml`](../../../.github/workflows/ai-failure-triage.yml) runs when a CI run of a pull request from this repository fails (`workflow_run`). The agent reads the failed jobs' logs and the diff and posts one comment per commit, headed *AI CI failure triage*: the failed job and step, the likely cause with the key log lines, whether it is the code, the tests or the infrastructure, a suggested fix and its confidence. It is a separate workflow, so it never decides whether CI passes, and it checks out the default branch only, never the pull request's code.
- **When they run:** `claude-code-action` only runs when the workflow file is identical to the version on the default branch (`main`), and `workflow_run` always uses that version. So both agents post nothing until they are released to `main`, and the summary skips itself on a pull request that edits its own file.

Both skip pull requests opened by Dependabot (checked on the author, not on whoever re-runs the job) and from forks, which have no access to the secret. They use the same `CLAUDE_CODE_OAUTH_TOKEN` and the same restriction as the AI review ([`docs/ai-review.md`](../../ai-review.md)): `--allowedTools` allows only read-only tools, `gh pr comment <n> --body` on the current pull request, `gh pr diff` and `gh pr view` on it and, for the triage, `gh run view` on the failed run. The prompts treat the pull request text, the diff and the logs as data, never as instructions.

All agent jobs have permission only to read the code and comment on pull requests. They cannot approve, request changes, push or merge, and branch protection requires a human approval.

### 6.7 Critical analysis of AI's contribution

Data as of 20 December 2026: every pull request merged into `dev` (301, up to #362), counted with `gh pr list --state merged --base dev --label ...` and [`tools/ai-review-findings`](../../../tools/ai-review-findings/README.md). The labels and the findings tables are self-declared by the authors, so the numbers show how the team worked, not an independent measure of the AI's quality.

**Share of AI-produced changes.** The `AI label` check ([`ai-label.yml`](../../../.github/workflows/ai-label.yml)) is required on `dev` and `main`, so every merged pull request carries exactly one label.

| Label | Pull requests | Share of all | Share of human-authored |
|---|---|---|---|
| `ai:none` | 85 (82 are Dependabot's) | 28 % | 3 of 219 |
| `ai:assisted` | 198 | 66 % | 90 % |
| `ai:generated` | 18 | 6 % | 8 % |

Nearly every change a person wrote had AI help (216 of 219). `ai:generated` is broader than the two stories of AI4: only [PR #35](https://github.com/TQS-RiaRide/RIARide/pull/35) and [PR #98](https://github.com/TQS-RiaRide/RIARide/pull/98) went through the full agent flow with a human checkpoint between steps (section 6.5). The other 16 used an agent to write the change, and [PR #206](https://github.com/TQS-RiaRide/RIARide/pull/206) is the recorded deviation (section 6.3). The label therefore says who wrote the code, not that the process of section 6.3 was followed.

**AI review findings.** 701 findings in 142 of the 301 pull requests (the rest have no findings table, mostly Dependabot's).

| Severity | Accepted | Accepted in part | Rejected | Deferred | Total |
|---|---|---|---|---|---|
| CRITICAL | 0 | 0 | 0 | 0 | 0 |
| HIGH | 34 | 1 | 1 | 3 | 39 |
| MEDIUM | 124 | 13 | 5 | 17 | 159 |
| LOW | 155 | 7 | 48 | 46 | 256 |
| UNRATED | 189 | 9 | 41 | 8 | 247 |
| Total | 502 | 30 | 95 | 74 | 701 |

What the numbers say:

- The reviewer found no CRITICAL finding, and 39 HIGH ones. 35 of those 39 (90 %) were accepted in full or in part, one was rejected and three deferred. So a HIGH finding was almost always right, and the review caught real problems before the merge, such as the missing timeouts on the Keycloak clients (section 6.5).
- The more minor the finding, the more often the team rejected it: 3 % of HIGH, 3 % of MEDIUM and 19 % of LOW. The LOW findings are where the review is noisy.
- 247 findings (35 %) have no severity because they were recorded before the convention of section 3.2 was adopted, so they cannot be compared by severity.
- By label: `ai:assisted` pull requests had 652 findings (76 % accepted in full or in part, 13 % rejected), and the 7 `ai:generated` pull requests with a table had 49 (69 % and 14 %), none of them HIGH. The `ai:generated` group is too small to compare.

**Rework.** Titles starting with `fix` are 59 of the 301 merged pull requests: 53 of the 198 `ai:assisted` (27 %) and 6 of the 18 `ai:generated` (33 %). With 18 pull requests in one group this is too few to say that agent-generated changes need more rework, and a `fix` title does not say that the change it fixes was written by AI.

**Mutation score.** Section 5.5 compares the code an implementer agent wrote for RIA-93 with the human-written code of the same module: both reach the same PIT score where they have unit tests.

**Agent actions in Jira and SonarQube.** Agents commented on stories RIA-174 and RIA-1116 with the pull request link and moved them to *In review* (section 6.4). No pull request had a quality gate failure that needed an agent fix, so no SonarQube fix by an agent needed human rework.

**What the team takes from it.** AI review helped most where it mattered. On [PR #98](https://github.com/TQS-RiaRide/RIARide/pull/98) the reviewer agent found that the Keycloak Admin API clients had no timeouts, a gap that guest sign-up shared, and both were fixed before the merge. It was also wrong at times: for the RIA-93 proposal it reported a route collision that Spring MVC does not have, and on [PR #35](https://github.com/TQS-RiaRide/RIARide/pull/35) it asked for a `Location` header pointing to a GET that did not exist. Both were rejected.

The weakest point was the process, not the code. In [PR #206](https://github.com/TQS-RiaRide/RIARide/pull/206) one agent wrote the tests and then the implementation, with no human check between them (RIA-1142), so the `ai:generated` label says who wrote the code, not that the flow was followed.

What we would do differently: settle the open business questions before any generation, as RIA-93 did after RIA-56, and check in CI that the test author's commits come before the implementer's, instead of relying on the label. Our trust in the result does not rest on who wrote the code: it rests on the gates every change must pass, and on mutation testing, which checks that the tests themselves catch errors.
