# 4. Architecture

> Section 4 of the Product Specification report (RIA-16), final version (I5, 20 December 2026). The PDF is [`docs/product-specification-final.pdf`](../../product-specification-final.pdf). The [architecture proposal](../../architecture/README.md) is the source of truth, and each decision has a record in [`adr/`](../../architecture/adr/). This section condenses them.

## 4.1 Key requirements and constraints

- **Fixed stack:** Spring Boot and Java 21 for the backend; a responsive web UI.
- **Telemetry:** the fleet simulator runs as a separate service, read through one interface behind an adapter. Replacing the simulator changes only that adapter.
- **Payments:** a payment sandbox behind an adapter, covered by integration tests.
- **Delivery:** production is described as code, and `main` deploys automatically, with representative data, to an environment the teaching staff can reach.
- **Evidence of quality:** module boundaries, adapters and flows must be testable in isolation, and the quality gate must block merges.
- **Team size:** four people and five weeks call for one deployable and few moving parts.

The [traceability table](../../architecture/README.md#traceability-to-the-assignment) maps each requirement of the assignment guidelines to where the architecture answers it. Of the three gaps that were open questions for the Product Owner, two are now answered in the product: who may use which vehicles, by the allowed vehicle types per hotel (BR14, draft, RIA-3823), and problem reports by end users, by the guest's report on the bike of their trip (RIA-3830). Booking for a period is still open.

## 4.2 Non-functional requirements and SLOs

*Proposed by the QA Engineer and confirmed by the team (RIA-163).*

The SLOs cover what a guest notices first (booking speed and failures), what the fleet depends on (fresh telemetry) and whether the service is up. Each one is measured from the backend's own metrics, so the alerts and the tests use the same numbers.

| ID | Objective | Metric and target | Verified by |
|---|---|---|---|
| SLO1 | Booking and starting a trip is fast at peak load | p95 latency of the book and start requests < 500 ms with 50 concurrent virtual users | k6 `load` and `peak` scenarios of `load/book-and-start.js` with thresholds, before each tag from I4 (QA Manual, section 5.4); Grafana alert in staging, and in production once monitoring runs there |
| SLO2 | The API rarely fails | Server errors (5xx) < 1 % of requests; business rejections (4xx) do not count | k6 `http_req_failed` threshold in the same run, with `http.setResponseCallback(http.expectedStatuses({ min: 200, max: 499 }))` so only 5xx count as failed; Grafana alert on the 5xx rate in staging, and in production once monitoring runs there |
| SLO3 | Telemetry is processed promptly | p95 of the telemetry lag (`received_at` minus `emitted_at`) < 5 s with the simulator emitting 10 readings per second | Simulator run at that rate on staging, read from the Micrometer telemetry lag histogram; Grafana alerts on its p95 and on a stopped feed in staging, and in production once monitoring runs there |
| SLO4 | The service is available | 99 % of health checks succeed per week | Prometheus scraping the backend and its health gauge (`up`, `riaride_health_up`) on staging, and on production once monitoring runs there; Grafana health panels and alert |

The alert rules for each SLO are in the QA Manual, section 4.3.

**Results at 20 December.**

| ID | Status |
|---|---|
| SLO1 | Met in local runs only. `load/book-and-start.js` (RIA-126) ran its `load` scenario at 50 virtual users on the Compose stack on 12 December: p95 of 18.2 ms for booking and 12.7 ms for starting, against a target of 500 ms ([`load/results/2026-12-12-book-and-start-local.md`](../../../load/results/2026-12-12-book-and-start-local.md)). The run against staging has not completed: the `Load` runs of 20 December failed while seeding the data, before k6 started ([run 50636229823](https://github.com/TQS-RiaRide/RIARide/actions/runs/50636229823)), so the SLO is not shown on the deployed system |
| SLO2 | Met in the same local run: 0 of 15 382 requests failed with a server error. 273 of 3 245 bookings were refused with a 4xx answer, which SLO2 does not count. The run did not record the reason, and a 20-user run refused none. The likely cause is RIA-1134: a bike last reported unlocked cannot be booked, and a virtual user books again 2 to 5 s after ending its trip |
| SLO3 | Not measured. The telemetry lag is a metric with a p95 alert (RIA-123, RIA-143), but the simulator has not run at 10 readings per second against a deployed stack |
| SLO4 | Monitored on staging since the monitoring stack was deployed there (RIA-175), with the `slo4-backend-unavailable` alert. No weekly availability figure has been recorded |

Other non-functional requirements already have a fixed target and an automated check:

- **Accessibility:** no `serious` or `critical` axe violations on the core pages, in both languages (Playwright suite).
- **Security:** no unresolved HIGH or CRITICAL dependency finding (OWASP Dependency-Check failing at CVSS ≥ 7, `npm audit`, `pip-audit`, Trivy on images).
- **Maintainability:** the SonarQube quality gate on new code (coverage ≥ 80 %, duplication ≤ 3 %, A ratings, all hotspots reviewed) blocks the merge.

## 4.3 Architectural view

![System context](../../architecture/diagrams/01-system-context.drawio.svg)

Guests, RodaLeve operators and technicians, Marés hotel managers and admins use one web application. Stripe test mode processes payments, and the simulator stands in for the e-bikes. A public GBFS v3.0 feed lets trip-planning apps read the hubs and bikes (RIA-1116).

![Containers](../../architecture/diagrams/02-containers.drawio.svg)

Each box with the Docker icon runs as its own container in the Compose stack; the browser and Stripe do not.

| Container | Technology | Responsibility |
|---|---|---|
| Reverse proxy and SPA | nginx, React build | Single public origin, TLS, routes `/api/v1`, `/auth` and `/grafana` |
| Backend | Spring Boot, Java 21 | All business logic, REST API, OAuth2 resource server |
| PostgreSQL | One server | Databases `riaride` and `keycloak` |
| Keycloak | OIDC provider | Credentials, login pages, roles |
| Mosquitto | MQTT broker | Telemetry and commands, internal network only |
| Simulator | Python, paho-mqtt | Stands in for the e-bikes: emits telemetry per vehicle, reacts to commands |
| Prometheus *(monitoring)* | Metrics store | Scrapes the backend's Actuator metrics; the backoffice reads technical metrics from it |
| Grafana *(monitoring)* | Dashboards and alerts | Dashboards and SLO alerts by email |

Prometheus and Grafana, with Loki and Alloy for the logs, run in the same Compose project but outside the system boundary: they observe RiaRide, and no user flow depends on them. If Prometheus is down, only the backoffice's technical metrics are unavailable.

![Backend modules](../../architecture/diagrams/03-backend-modules.drawio.svg)

The backend is a modular monolith ([ADR 0001](../../architecture/adr/0001-modular-monolith.md)). Spring Modulith checks the allowed dependencies in a test that fails the build on a violation ([ADR 0002](../../architecture/adr/0002-spring-modulith.md)). Ports and adapters are used only at the external integrations: `telemetry` for MQTT, `payments` for Stripe and `accounts` for Keycloak.

![Backend components](../../architecture/diagrams/11-backend-components.drawio.svg)

Requests enter through the REST controllers, protected by Spring Security, and reach the business modules. Modules reach PostgreSQL through JPA repositories, and Keycloak, Mosquitto and Stripe only through their adapters. Inside, every module has the same layers: controller, service, domain and repository; only its top-level package is public.

### Module interactions

A module calls another module's public API for queries and for commands whose result it needs now. For side effects elsewhere, it publishes an event, handled after commit. Spring Modulith stores each event in PostgreSQL until its listener succeeds, so a crash does not lose a refund or an overtime charge. A pass that ends during a trip closes only when that trip ends; one that ends with no trip in progress is closed by a scheduled job. Its deposit is refunded only when no trip is waiting for its overtime and no maintenance ticket linked to it is open.

**Guest registration.** The backend checks the stay code, creates the user through the Keycloak Admin API, and deletes that user if the local insert fails.

![Registration](../../architecture/diagrams/05-seq-registration.drawio.svg)

The sign-up request is `POST /api/v1/guests`.

**Booking and starting a trip.** Starting immediately creates a reservation first, so there is one code path. The trip stays `STARTING` until telemetry confirms the unlock. Without confirmation before the timeout, the trip fails, the platform sends `LOCK` in case the vehicle did unlock, and the pass stays inactive. A late unlock confirmation for a failed trip gets another `LOCK`. A pass holds at most one active reservation.

![Book and start](../../architecture/diagrams/06-seq-book-start-trip.drawio.svg)

**Ending a trip.** A full hub rejects the end of the trip and lists the nearest hubs with a free slot. Overtime is the time beyond the earliest of the maximum trip duration, the pass expiry and check-out, in 15-minute blocks. It is charged after commit, so a Stripe outage does not stop a guest from ending a trip. Transient failures are retried with backoff. A permanent failure, such as a declined card, is taken from the deposit and flagged on the operator dashboard.

![End trip](../../architecture/diagrams/07-seq-end-trip-overtime.drawio.svg)

**Faults.** `maintenance` opens one ticket per fault, whether telemetry reports it, an operator opens it or the guest of the trip reports it (RIA-3830). `fleet` takes the vehicle out of service, or flags it `maintenancePending` while a trip is in progress. `trips` cancels the vehicle's reservation and links the ticket to the trip and pass of the guest who used the bike: the trip of the guest's report, or else the latest trip in use or ended within 24 hours (RIA-114). While a linked ticket is open, the deposit stays held. When the technician closes it with the damage attributed to the guest, `passes` marks the deposit as withheld in the same transaction, so both happen or neither does; a deposit already settled is refused with 409, and the close is rolled back. Fault events are deduplicated by `messageId` but never dropped as stale, because MQTT does not order messages across topics.

### Integration contracts

#### External integrations

| Integration | Interface (port) | Protocol | Adapter | How it is tested |
|---|---|---|---|---|
| Fleet simulator | `TelemetryReceiver`, `VehicleCommands` | MQTT through Mosquitto, QoS 1, JSON messages | MQTT adapter in `telemetry` | Integration tests against Mosquitto in Testcontainers; message formats checked against JSON Schemas by the simulator's and the backend's tests |
| Payment sandbox | `PaymentGateway` | HTTPS to the Stripe API in test mode, with an idempotency key per operation | Stripe adapter in `payments` | Integration tests against a WireMock stub of the Stripe API, including transient and permanent failures |
| Identity provider | Keycloak | OIDC (Authorization Code with PKCE); Admin API over HTTPS for guest registration | Keycloak adapter in `accounts` | Integration tests against a Keycloak container |
| GBFS feed | Public GBFS v3.0 feed (RIA-1116) | — | — | The feed is validated against the official GBFS v3.0 JSON schemas by `GbfsFeedIT`; merged on 12 December, in I5 |

**MQTT** ([ADR 0006](../../architecture/adr/0006-mqtt-integration.md)). Both directions use QoS 1, and the consumer ignores repeated or out-of-order messages.

| Topic | Direction | Content |
|---|---|---|
| `riaride/vehicles/{id}/telemetry` | Simulator to platform | Battery, position or hub, lock state |
| `riaride/vehicles/{id}/events` | Simulator to platform | Fault events |
| `riaride/vehicles/{id}/commands` | Platform to simulator | `UNLOCK`, `LOCK`, `SWAP_BATTERY` (RIA-3822) |
| `riaride/vehicles/{id}/registration` | Platform to simulator | Retained: the vehicles that exist and where each one is |
| `riaride/simulator/status` | Simulator to platform | Retained status and last will |

The message formats are JSON Schemas in [`contracts/mqtt/`](../../../contracts/mqtt/), shared by the simulator and the backend adapter. `{id}` in the topics is the vehicle code (for example, `EB-101`), not the platform's vehicle id. `hubId` is the platform's hub id, so the simulator's demo fleet uses the same hub ids as the seed data. `hubId` is optional on `LOCK`: without it, the vehicle locks where it is. Every command carries `emittedAt`, and the simulator ignores a command older than 30 s (BR13), so an `UNLOCK` the platform already gave up on is not applied when the simulator reconnects.

**Payments** ([ADR 0008](../../architecture/adr/0008-stripe-test-mode.md)). `PaymentGateway` offers charges and refunds, each with an idempotency key. The purchase saves the payment method in Stripe, and overtime is charged to it off-session.

A battery swap recorded by a technician sends `SWAP_BATTERY` to the simulator after commit, so the vehicle reports 100 % from then on (RIA-3822).

**REST.** Versioned under `/api/v1` and documented with OpenAPI. Errors use RFC 9457 Problem Details.

## 4.4 Deployment view

![Deployment](../../architecture/diagrams/09-deployment.drawio.svg)

A merge to `main` builds and tests in GitHub Actions, scans the images with Trivy, pushes them to GHCR and deploys them to a staging Compose stack on the university VM, through a self-hosted runner. A release tag promotes the same images to production after a manual approval ([ADR 0011](../../architecture/adr/0011-deployment.md)). The only public port is 443. Secrets come from GitHub environment secrets, never from files on the VM. The local development stack ([`infra/compose.yaml`](../../../infra/compose.yaml)) runs the same containers.

Staging runs on the university VM at `https://deti-tqs-10.ua.pt:8443` (the proxy's HTTPS port; Grafana is at `/grafana/`), first deployed with the `Deploy` workflow on 14 and 15 December, with the demo data and the demo users. Since 20 December it deploys after each green commit on `main` ([Publish run 50566767125](https://github.com/TQS-RiaRide/RIARide/actions/runs/50566767125)). Production runs at `https://deti-tqs-10.ua.pt` (port 443; without monitoring until its next release, when the shared monitoring stack merged into `main` on 20 December watches it too, RIA-175), from the release tag `v0.4.2` ([Release run 50616830968](https://github.com/TQS-RiaRide/RIARide/actions/runs/50616830968)); the run links are in the QA Manual's compliance table (D3 to D5). The hosts and ports of the individual containers are in [`infra/deploy/README.md`](../../../infra/deploy/README.md).
