# Load tests

k6 scripts, run with the `grafana/k6` image (pinned by digest, no local install).

## `api-metrics.js`: compare k6 with the technical metrics (RIA-123)

Ramps to 50 virtual users in 30 s, holds them for 3 minutes and ramps down in 15 s. Each iteration calls `GET /api/v1/pass-prices`, checks for 200 and sleeps 0.2 s. Thresholds: `http_req_duration` p95 < 500 ms and `http_req_failed` rate < 1 %. As in SLO2, a 4xx answer is not a failure.

It uses the public price list because it needs no login, no seed data and changes no state, so it can run on any stack and loads only the API and its metrics. That is all the run needs: its purpose is to give the backend's technical metrics (the hotel backoffice page and the Grafana dashboard) a known load to be compared with.

```sh
# from the repository root; BASE_URL defaults to http://localhost:8080
docker run --rm --user "$(id -u):$(id -g)" --network host -e BASE_URL=http://localhost:8080 \
  -v "$PWD/load:/load:ro" -v "$PWD/load/results:/load/results" \
  grafana/k6@sha256:3d8e5c7f1d53ec59408c2ffbd9943602a0985ffcbd4a2430ec00f3ffca89796e run --summary-export /load/results/api-metrics-summary.json /load/api-metrics.js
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

## Limit of this evidence

This run is **not** the SLO1 book-and-start load test (QA Manual 5.4). T5 for RIA-123 is only partly evidenced until that test exists; the same comparison must be repeated with it.
