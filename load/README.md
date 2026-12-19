# Load tests

k6 scripts, run with the `grafana/k6` image (pinned by digest, no local install).

## `book-and-start.js`: the SLO1 and SLO2 load test (T5)

The guest's critical flow under load (QA Manual 5.4): each virtual user books its bike, starts a trip, waits for the telemetry that confirms the unlock, rides for 3 to 6 s, ends the trip at the next hub and thinks for 2 to 5 s, again and again. The thresholds are the SLOs of the Product Specification (section 4.2), and a miss fails the run.

| Scenario (`SCENARIO`) | Load | Thresholds |
|---|---|---|
| `smoke` (default) | 1 virtual user, 1 minute | p95 < 500 ms on book and on start, no failed request, every check passes |
| `load` | Ramp to 50 virtual users in 2 minutes, hold for 7.5, down in 0.5 (10 minutes) | p95 < 500 ms on book and on start (SLO1), failed requests < 1 % (SLO2) |
| `peak` | High-season morning surge: 15 virtual users for 1 minute, up to 50 in 1, 50 for 5, back to 15 in 1, 15 for 1 (9 minutes) | As `load` |
| `stress` (T10) | Steps from 10 to 25 to 50 virtual users, holds 50 for 3 minutes, then back to 10 for 5 (13 minutes). The virtual users think 0.2 to 0.5 s instead of 2 to 5, so 50 of them send about ten times the requests of `load` | Loose: p95 < 1.5 s on book and on start, failed requests < 5 %. It fails only when the platform breaks; the recovery (p95 back under 500 ms in the last 3 minutes) is read in Grafana |
| `soak` (T10) | 25 virtual users for an hour (2 minutes up, 56 held, 2 down) | As `load`. The backend's memory and its database pool are read in Grafana over the same hour |

The latency thresholds read the requests tagged `endpoint:book` and `endpoint:start`. The error threshold reads the whole trip flow (`flow:trip`: book, start, polling the trip, end). As in SLO2, a 4xx answer is a business rejection, not a failed request. The checks (book, start, unlock confirmed, end) catch a cycle that a rejection breaks: in `load` and `peak` they are reported in the summary, not a threshold, since the SLOs set none, so a run that passes with a low check rate must say so in its record. Only the smoke scenario requires every check to pass, before the main run starts. `unlock_confirmation_ms` reports how long the unlock took to be confirmed (BR13 fails a trip after 30 s; the virtual user stops waiting at 35 s).

**A broken cycle resumes.** A virtual user remembers the trip it started until it sees it end. When a cycle breaks (an unlock not confirmed, a failed end, an error), the next cycle reads that trip from the platform and ends it, waits for it, or forgets it and starts again on the booking still held. One broken cycle is then one failed check, not a failure in every later cycle. A login that fails again after a refused refresh also counts as a failed check, after the think time, so a broken Keycloak fails the run instead of going unseen.

**Workload model.** The load must stress the service, not the business rules, so every virtual user has its own guest `loadtest.NNN`, stay pass and bike `LT-NNN` from a dedicated seed ([`infra/loadtest/`](../infra/loadtest/), 50 of each on five hubs of their own), separate from the demo data. The seed is reset before each run, so runs are comparable, and removed afterwards. `LoadtestSeedIT` checks both. While the data is seeded, the simulator raises no random faults (`SIMULATOR_FAULT_PROBABILITY=0`): a fault takes a bike out of service, and with it the one virtual user that rides it, which would fail the run for a reason that is not an SLO. `remove` restores the usual rate.

**Login.** `setup()` logs every guest in before the run, so token requests are never measured (they are tagged `flow:auth`), and each virtual user refreshes its access token before it expires (5 minutes, shorter than a run). Deployed realms have no client that allows the password grant, so k6 logs in as the SPA does: the authorization code flow with PKCE on `riaride-spa`, posting the password to Keycloak's login page. The form's address comes from the page's `kcContext` (the Keycloakify theme renders the form in the browser).

The pure helpers (`lib/oidc.js`, `lib/workload.js`) have unit tests, run in CI:

```sh
cd load && npm test
```

### Run it on the local stack

Start the stack with `--profile app --profile sim` (the simulator answers the unlock and lock of the loadtest bikes). Then, from the repository root, with any password for the loadtest users:

```sh
export LOADTEST_GUEST_PASSWORD=...
infra/loadtest/loadtest-data-local.sh seed      # reset the data, create and link the users, restart backend and simulator
docker run --rm --user "$(id -u):$(id -g)" --network host -e SCENARIO=smoke -e LOADTEST_GUEST_PASSWORD \
  -v "$PWD/load:/load:ro" -v "$PWD/load/results:/load/results" \
  grafana/k6@sha256:3d8e5c7f1d53ec59408c2ffbd9943602a0985ffcbd4a2430ec00f3ffca89796e run --summary-export /load/results/smoke-summary.json /load/book-and-start.js
infra/loadtest/loadtest-data-local.sh remove    # after the last run
```

Seed again before each run, and use `-e SCENARIO=load` or `-e SCENARIO=peak` (with a matching summary name) for the longer runs. `BASE_URL`, `KEYCLOAK_URL` and `REDIRECT_URI` default to the local stack (`http://localhost:8080`, `http://localhost:8180`, `http://localhost:8081/`). The first seed creates the 50 Keycloak users, which takes about two minutes; later seeds keep them.

### Run it against staging

The [`Load`](../.github/workflows/load.yml) workflow, on demand (`gh workflow run load.yml -f scenario=load -f generator=github-hosted`, once it is on `main`). It seeds staging on the VM, runs the smoke scenario and then the chosen one, and always removes the data afterwards. The run waits for a staging deploy in progress, and holds the next one back. k6 runs on a GitHub-hosted runner, so it does not share the VM with what it measures; `generator=vm` runs it on the VM instead, if staging cannot be reached from outside the university, and `run-info.txt` says which one ran. The text and JSON summaries are kept as the artifact `k6-<scenario>-<run id>` for 90 days. It needs the `LOADTEST_GUEST_PASSWORD` secret of the `staging` environment ([`infra/deploy/README.md`](../infra/deploy/README.md)).

## `api-metrics.js`: compare k6 with the technical metrics (RIA-123)

Ramps to 50 virtual users in 30 s, holds them for 3 minutes and ramps down in 15 s. Each iteration calls `GET /api/v1/pass-prices`, checks for 200 and sleeps 0.2 s. Thresholds: `http_req_duration` p95 < 500 ms and `http_req_failed` rate < 1 %. As in SLO2, a 4xx answer is not a failure.

It uses the public price list because it needs no login, no seed data and changes no state, so it can run on any stack and loads only the API and its metrics. That is all the run needs: its purpose is to give the backend's technical metrics (the hotel backoffice page and the Grafana dashboard) a known load to be compared with.

```sh
# from the repository root; BASE_URL defaults to http://localhost:8080
docker run --rm --user "$(id -u):$(id -g)" --network host -e BASE_URL=http://localhost:8080 \
  -v "$PWD/load:/load:ro" -v "$PWD/load/results:/load/results" \
  grafana/k6@sha256:3d8e5c7f1d53ec59408c2ffbd9943602a0985ffcbd4a2430ec00f3ffca89796e run --summary-export /load/results/api-metrics-summary.json /load/api-metrics.js
```

To compare the exported k6 summary with a saved `GET /api/v1/tech-metrics` response programmatically:

```sh
node load/compare-tech-metrics.mjs load/results/api-metrics-summary.json load/results/tech-metrics.json
```

The recorded run used the command without `--user`; this form was checked on 12 December with one iteration and no network, and wrote the summary. `--user` lets k6 write to `results/` (the image runs as another user, and the summary would fail with "permission denied"). `--network host` makes `localhost` the host. `results/` is mounted read-write: `--summary-export` makes k6 write `api-metrics-summary.json` there (git-ignored); the text summary goes to the terminal. The script imports only k6's built-in modules, so it runs offline with the pinned image.

### Comparison procedure

1. Start the stack with `--profile app --profile monitoring` (add `--profile sim` for the telemetry lag), or run the backend with `./mvnw spring-boot:run` and start `--profile monitoring`. **Restart the backend first**, so the meters "since startup" equal "during the run".
2. Run k6 with the command above.
3. In the last minute of the steady stage, read back to back: the technical metrics on the backoffice page (`/backoffice` as a hotel manager, or `GET /api/v1/tech-metrics` with a manager token) and the Grafana dashboard (or Prometheus's `/api/v1/query` with the dashboard's three queries).
4. Record the values and the verdict per criterion in [`results/`](results/).

| Criterion | Match |
|---|---|
| API p95 | The page and Grafana are within ±10 % of each other (same meter, but the percentile is a rotating 2-minute window and the scrape can be up to 5 s old). k6's `p(95)` is within ±(20 ms or 25 %, whichever is larger) of the page's: k6 adds the client side and covers the ramp, the page covers the last window, so either may be higher |
| Error rate | The page and Grafana are equal to one decimal; k6's `http_req_failed` rate (in %) is within 0.1 percentage point of them |
| Telemetry lag | The page and Grafana are within 0.5 s of each other (the simulator emits every 5 s; needs `--profile sim`) |

Local runs so far: [`results/2026-12-12-book-and-start-local.md`](results/2026-12-12-book-and-start-local.md).

## Limit of this evidence

The RIA-123 run above loaded `pass-prices`, not the book-and-start flow. The same comparison of k6 with the technical metrics is still to be repeated during a `load` run of `book-and-start.js` against staging, and recorded in `results/`.
