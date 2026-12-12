# RIA-123: k6 run compared with the technical metrics

Check for T5 (QA Manual 5.4), procedure in [`../README.md`](../README.md).

- **Date:** 2026-12-10, k6 started about 15:00 UTC; values read at 15:03:06 and 15:03:13 UTC, inside the steady stage (3 minutes at 50 virtual users).
- **Commit:** branch HEAD `6da6f050` when the script was committed and run (the record itself is committed after); the backend and dashboard queries are those of the branch `feat/RIA-123-metrics-prometheus-grafana` at that commit.
- **How it ran:** backend from source (`./mvnw spring-boot:run`, JDK 21) on the host against a fresh database `riaride_k6` in the Compose PostgreSQL (the `riaride` database of the local volume has a Flyway checksum mismatch on migration 22, cause not investigated); started a few minutes before the run, so "since startup" equals "during the run". Compose services `postgres`, `keycloak`, `mosquitto`, `prometheus`, `grafana` and the `simulator` (43 vehicles) with `POSTGRES_PORT=5433`, `GRAFANA_PORT=3001`, `PROMETHEUS_PORT=9091`. Prometheus scraped `host.docker.internal:8080` (up); the `backend:8080` target was down, as expected without the `app` profile.
- **k6** (`grafana/k6@sha256:3d8e5c7f1d53ec59408c2ffbd9943602a0985ffcbd4a2430ec00f3ffca89796e`, `pass-prices`): 49 474 requests (220.8/s), `http_req_duration` p95 = 5.88 ms, `http_req_failed` = 0.00 %, all checks passed, both thresholds passed. This run did not use `--user`, so the summary JSON could not be written (permission denied for the container user) and none was saved; the run itself is valid. The `--user` form of the command, now in the README, has not been run yet.

## What was read

The backend's values are the meters of `GET /actuator/prometheus`, which the metrics page (`GET /api/v1/tech-metrics`) reads. **The backoffice page itself was not read in this run** (no user token, by decision): a person should check it in a browser at a later run. The Grafana values are Prometheus's `/api/v1/query` with the three queries of the dashboard.

| Metric | backend meters (/actuator/prometheus, what the metrics page reads) | Grafana (Prometheus queries) | k6 |
|---|---|---|---|
| API p95, reading 1 (15:03:06) | 4.948 ms (`0.004947968` s) | 4.948 ms | 5.88 ms |
| API p95, reading 2 (15:03:13) | 4.948 ms | 4.948 ms | |
| Error rate | 0 % (0 server errors of 38 697 requests; 0 of 40 666 in reading 2) | 0 % | 0.00 % |
| Telemetry lag, reading 1 | 0.032 s | 0.039 s | n/a |
| Telemetry lag, reading 2 | 0.036 s | 0.031 s | n/a |

After the run, `riaride_api_requests_total` was 49 474, equal to k6's request count, and `riaride_api_server_errors_total` was 0.

## Criteria

| Criterion | Result | Detail |
|---|---|---|
| API p95, meters vs Grafana within ±10 % (same meter, so agreement is expected) | Pass | Identical (4.948 ms) in both readings |
| API p95, k6 within ±(20 ms or 25 %) of the meters | Pass | 5.88 ms against 4.95 ms: 0.93 ms apart (limit 20 ms) |
| Error rate, meters equal Grafana to one decimal | Pass | 0.0 % and 0.0 % |
| Error rate, k6 within 0.1 point | Pass | 0.00 % |
| Telemetry lag, meters vs Grafana within 0.5 s | Pass | 0.007 s and 0.005 s apart |

Limits: the latencies are a few milliseconds, so the match says little about the percentile window at a realistic latency. The error rate was zero, so the criteria do not show that failures are counted equally; `PrometheusMetricsIT` covers that. This run is not the SLO1 book-and-start test, so T5 is only partly evidenced.

## Run it again

```sh
# from the repository root
docker compose -f infra/compose.yaml --profile monitoring up -d
# in another terminal (restart it just before k6; it keeps running):
#   (cd backend && ./mvnw spring-boot:run)
# then, back in the first terminal, from the repository root:
docker run --rm --user "$(id -u):$(id -g)" --network host -e BASE_URL=http://localhost:8080 \
  -v "$PWD/load:/load:ro" -v "$PWD/load/results:/load/results" \
  grafana/k6@sha256:3d8e5c7f1d53ec59408c2ffbd9943602a0985ffcbd4a2430ec00f3ffca89796e \
  run --summary-export /load/results/api-metrics-summary.json /load/api-metrics.js
```
