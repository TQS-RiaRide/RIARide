# 4. Architecture

> Section 4 of the Product Specification report (RIA-16), final version (I5, 20 December 2026). The PDF is [`docs/product-specification-final.pdf`](../../product-specification-final.pdf). The [architecture proposal](../../architecture/README.md) is the source of truth, and each decision has a record in [`adr/`](../../architecture/adr/). This section condenses them.

## 4.1 Key requirements and constraints

- Fixed stack: Spring Boot and Java 21 for the backend; a responsive web UI.
- Telemetry: the fleet simulator runs as a separate service, read through one interface behind an adapter. Replacing the simulator changes only that adapter.
- Payments: a payment sandbox behind an adapter, covered by integration tests.
- Delivery: production is described as code, and main deploys automatically, with representative data, to an environment the teaching staff can reach.
- Evidence of quality: module boundaries, adapters and flows must be testable in isolation, and the quality gate must block merges.
- Team size: four people and five one-week iterations after a kick-off week call for one deployable and few moving parts.

The traceability table in the architecture proposal (docs/architecture/README.md) maps each requirement of the assignment guidelines to where the architecture answers it. Of the three open questions in the proposal, two have an answer in the product: the allowed vehicle types per hotel (BR14), and problem reports by the guest. Booking for a period remains open.

## 4.2 Non-functional requirements and SLOs

The SLOs cover what a guest notices first (booking speed and failures), what the fleet depends on (fresh telemetry) and whether the service is up.

| ID | Objective | Target | Status |
|---|---|---|---|
| SLO1 | Booking and starting a trip is fast at peak load | p95 < 500 ms with 50 concurrent virtual users | Met |
| SLO2 | The API rarely fails | Server errors (5xx) < 1 % of requests | Met |
| SLO3 | Telemetry is processed promptly | p95 of telemetry lag < 5 s at 10 readings per second | Not measured |
| SLO4 | The service is available | 99 % of health checks succeed per week | Monitored |

SLO1 and SLO2 were measured on staging on 20 December, with the k6 load test at 50 virtual users. The alert rules for each SLO are in the QA Manual, section 4.3.

Accessibility has no serious or critical axe violations on the core pages, in both languages. Security has no unresolved HIGH or CRITICAL dependency findings, and the SonarQube quality gate blocks merges that fall below the maintainability target.

## 4.3 Architecture view

### 4.3.1 System architecture

![System context](../../architecture/diagrams/01-system-context.drawio.svg)

Guests, RodaLeve operators and technicians, Marés hotel managers and admins use one web application. Stripe test mode processes payments, and the simulator stands in for the e-bikes. A public GBFS v3.0 feed lets trip-planning apps read the hubs and bikes.

![Containers](../../architecture/diagrams/02-containers.drawio.svg)

| Container | Technology | Responsibility |
|---|---|---|
| Reverse proxy and SPA | nginx, React build | Single public origin, TLS, routes /api/v1, /auth and /grafana |
| Backend | Spring Boot, Java 21 | All business logic, REST API, OAuth2 resource server |
| PostgreSQL | One server | Databases riaride and keycloak |
| Keycloak | OIDC provider | Credentials, login pages, roles |
| Mosquitto | MQTT broker | Telemetry and commands, internal network only |
| Simulator | Python, paho-mqtt | Stands in for the e-bikes: emits telemetry per vehicle, reacts to commands |
| Prometheus (monitoring) | Metrics store | Scrapes the backend’s Actuator metrics; the backoffice reads technical metrics from it |
| Grafana (monitoring) | Dashboards and alerts | Dashboards and SLO alerts by email |

Each box with the Docker icon runs as its own container in the Compose stack; the browser and Stripe do not. Prometheus and Grafana, with Loki and Alloy for the logs, run in the same Compose project but outside the system boundary: they observe RiaRide, and no user flow depends on them. If Prometheus is down, only the backoffice’s technical metrics are unavailable.

![Backend modules](../../architecture/diagrams/03-backend-modules.drawio.svg)

The backend is a modular monolith (ADR 0001). Spring Modulith checks the allowed dependencies in a test that fails the build on a violation (ADR 0002). Ports and adapters are used only at the external integrations: telemetry for MQTT, payments for Stripe and accounts for Keycloak.

![Backend components](../../architecture/diagrams/11-backend-components.drawio.svg)

Requests enter through the REST controllers, protected by Spring Security, and reach the business modules. Modules reach PostgreSQL through JPA repositories, and Keycloak, Mosquitto and Stripe only through their adapters. Inside, every module has the same layers: controller, service, domain and repository; only its top-level package is public.

### 4.3.2 Module interactions

A module calls another module’s public API for queries and for commands whose result it needs now. For side effects elsewhere, it publishes an event, handled after commit. Spring Modulith stores each event in PostgreSQL until its listener succeeds, so a crash does not lose a refund or an overtime charge. A pass that ends during a trip closes only when that trip ends; one that ends with no trip in progress is closed by a scheduled job. Its deposit is refunded only when no trip is waiting for its overtime and no maintenance ticket linked to it is open.

### 4.3.3 Guest registration

The backend checks the stay code, creates the user through the Keycloak Admin API, and deletes that user if the local insert fails. The sign-up request is POST /api/v1/guests.

![Registration](../../architecture/diagrams/05-seq-registration.drawio.svg)

### 4.3.4 Booking and starting a trip

Starting immediately creates a reservation first, so there is one code path. The trip stays STARTING until telemetry confirms the unlock. Without confirmation before the timeout, the trip fails, the platform sends LOCK in case the vehicle did unlock, and the pass stays inactive. A late unlock confirmation for a failed trip gets another LOCK. A pass holds at most one active reservation.

![Book and start](../../architecture/diagrams/06-seq-book-start-trip.drawio.svg)

### 4.3.5 Ending a trip

A full hub rejects the end of the trip and lists the nearest hubs with a free slot. Overtime is the time beyond the earliest of the maximum trip duration, the pass expiry and check-out, in 15-minute blocks. It is charged after commit, so a Stripe outage does not stop a guest from ending a trip. Transient failures are retried with backoff. A permanent failure, such as a declined card, is taken from the deposit and flagged on the operator dashboard.

![End trip and overtime](../../architecture/diagrams/07-seq-end-trip-overtime.drawio.svg)

### 4.3.6 Faults

The maintenance module opens one ticket per fault, whether telemetry reports it, an operator opens it or the guest of the trip reports it. The fleet module takes the vehicle out of service, or flags it maintenancePending while a trip is in progress. The trips module cancels the vehicle’s reservation and links the ticket to the trip and pass of the guest who used the bike: the trip of the guest’s report, or else the latest trip in use or ended within 24 hours. While a linked ticket is open, the deposit stays held. When the technician closes it with the damage attributed to the guest, the passes module marks the deposit as withheld in the same transaction, so both happen or neither does; a deposit already settled is refused with 409, and the close is rolled back. Fault events are deduplicated by messageId but never dropped as stale, because MQTT does not order messages across topics.

### 4.3.7 External integrations

| Integration | Interface (port) | Protocol | Adapter | How it is tested |
|---|---|---|---|---|
| Fleet simulator | TelemetryReceiver, VehicleCommands | MQTT through Mosquitto, QoS 1, JSON messages | MQTT adapter in telemetry | Integration tests against Mosquitto in Testcontainers; message formats checked against JSON Schemas by the simulator’s and the backend’s tests |
| Payment sandbox | PaymentGateway | HTTPS to the Stripe API in test mode, with an idempotency key per operation | Stripe adapter in payments | Integration tests against a WireMock stub of the Stripe API, including transient and permanent failures |
| Identity provider | Keycloak | OIDC (Authorization Code with PKCE); Admin API over HTTPS for guest registration | Keycloak adapter in accounts | Integration tests against a Keycloak container |
| GBFS feed | Public GBFS v3.0 feed | HTTPS, JSON files | None: a read-only public endpoint | The feed is validated against the official GBFS v3.0 JSON schemas by an integration test |

### 4.3.8 MQTT

Both directions use QoS 1, and the consumer ignores repeated or out-of-order messages (ADR 0006).

| Topic | Direction | Content |
|---|---|---|
| riaride/vehicles/{id}/telemetry | Simulator to platform | Battery, position or hub, lock state |
| riaride/vehicles/{id}/events | Simulator to platform | Fault events |
| riaride/vehicles/{id}/commands | Platform to simulator | UNLOCK, LOCK, SWAP_BATTERY |
| riaride/vehicles/{id}/registration | Platform to simulator | Retained: the vehicles that exist and where each one is |
| riaride/simulator/status | Simulator to platform | Retained status and last will |

The message formats are JSON Schemas in contracts/mqtt/, shared by the simulator and the backend adapter. {id} in the topics is the vehicle code (for example, EB-101), not the platform’s vehicle id. hubId is the platform’s hub id, so the simulator’s demo fleet uses the same hub ids as the seed data. hubId is optional on LOCK: without it, the vehicle locks where it is. Every command carries emittedAt, and the simulator ignores a command older than 30 s (BR13), so an UNLOCK the platform already gave up on is not applied when the simulator reconnects.

A battery swap recorded by a technician sends SWAP_BATTERY to the simulator after commit, so the vehicle reports 100 % from then on. Replacing the simulator, for example with one provided by the teaching team, only means replacing the MQTT adapter in telemetry, with no change to the ports or to other modules.

### 4.3.9 Payments

PaymentGateway offers charges and refunds, each with an idempotency key. The purchase saves the payment method in Stripe, and overtime is charged to it off-session (ADR 0008).

## 4.4 Deployment view

![Deployment](../../architecture/diagrams/09-deployment.drawio.svg)

A merge to main builds and tests the code in GitHub Actions, scans the images with Trivy, pushes them to GHCR and deploys them to a staging Compose stack on the university VM through a self-hosted runner. A release tag promotes the same images to production after a manual approval (ADR 0011). Staging is served at https://deti-tqs-10.ua.pt:8443 and production at https://deti-tqs-10.ua.pt (port 443); one monitoring stack watches staging and will watch production from its next release. Secrets come from GitHub environment secrets, never from files in the repository or on the VM. The links to the workflow runs are in the compliance table of the QA Manual (D3 to D5); the hosts and ports of each container are in infra/deploy/README.md.
