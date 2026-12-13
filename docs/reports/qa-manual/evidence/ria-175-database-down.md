# Evidence: database stopped while the platform runs (RIA-175)

Failure scenario of the deployment dashboard (QA Manual 4.3, practice D6), run on the local Compose stack with the `monitoring` profile on 2026-12-12 (MacBook Air, Docker Desktop, simulator running).

## Steps

```sh
docker compose -f infra/compose.yaml --profile app --profile sim --profile monitoring up -d --build
docker compose -f infra/compose.yaml stop postgres
curl -s -X POST http://localhost:8081/api/v1/guests -H 'Content-Type: application/json' \
  -d '{"email":"rita.sousa@example.test","password":"synthetic-pass-42","stayCode":"MRS7Q2KP"}'
docker compose -f infra/compose.yaml start postgres
```

## Results

| Check | Expected | Observed |
|---|---|---|
| "Health of each component" tile, database | DOWN within 1 minute | DOWN about 40 s after the stop (Hikari's 30 s connection timeout, then the next 10 s refresh) |
| "Health of each component" tile, backend | DOWN within 1 minute | DOWN at the same time (the overall status); "Backend reachable" stays UP, as the backend still answers |
| The sign-up request | 503, problem detail with a `traceId` | 503 after 30 s, `{"detail":"The service is temporarily unavailable. Try again in a few minutes.","status":503,"title":"Service unavailable","traceId":"6b1dbf4dec28b7361d1ab5585a41ab78"}` |
| "Failed requests per endpoint" | the failed request shows | `503 POST /api/v1/guests` |
| Logs panel, filtered by that `traceId` | the request's lines, with "The database could not be reached" and the exception | The ERROR line "The database could not be reached" with `DataAccessResourceFailureException` and its stack trace, and Hibernate's WARN lines, all with that `traceId` |
| After `start postgres` | every tile UP again | Every tile UP again on the next refresh, with no backend restart |

Screenshots in this folder: [`ria-175-dashboard-down.jpg`](ria-175-dashboard-down.jpg) (dashboard with the database down) and [`ria-175-logs-trace.jpg`](ria-175-logs-trace.jpg) (logs filtered by the trace id).

**Defect found and fixed.** In the first run, with the database stopped, the dashboard showed the backend unreachable and every panel empty: the health gauge was read during the scrape, and the database check waited for Hikari's 30 s connection timeout, longer than Prometheus' 10 s scrape timeout, so the whole scrape failed. The gauge now reads the indicators on a thread of its own every 10 s (`HealthMetrics`, `HealthMetricsTest`); the second run is the one above.

**Observation.** A request that needs the database waits Hikari's 30 s connection timeout before its 503. A shorter timeout would answer sooner but would also fail requests that only wait for a busy pool; it is left at the default.

The same scenario is automated, without Grafana, by `DatabaseUnavailableIT` (health DOWN, 503 with a `traceId`, the exception logged under that `traceId`).

## Memory of the monitoring containers

Measured with `docker stats --no-stream` with the whole platform and the simulator running (risk in the architecture, section 13). For comparison, the backend used 483 MiB and Keycloak 494 MiB.

| Container | Memory |
|---|---|
| prometheus | 45 MiB |
| loki | 73 MiB |
| alloy | 58 MiB |
| grafana | 134 MiB |
| **Total** | **310 MiB** |
