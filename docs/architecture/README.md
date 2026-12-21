# RiaRide architecture proposal

**Status:** proposed for iteration I1, pending team review.

This document describes how RiaRide is built and why. Each significant choice has a short decision record in [`adr/`](adr/). The diagrams in [`diagrams/`](diagrams/) are `.drawio.svg` files: GitHub renders them, and draw.io opens them for editing.

## 1. Drivers

| Driver | Consequence for the architecture |
|---|---|
| Spring Boot and Java 21 are required | Backend stack is fixed |
| Simulator is a separate service, read through one interface behind an adapter | `telemetry` module exposes ports; only its adapter knows MQTT |
| Payments sit behind an adapter with integration tests | `payments` module exposes a port; only its adapter knows Stripe |
| Production is described as code and deployed from `main` | Docker Compose, images built in CI |
| The grade depends on evidence of quality | Boundaries, adapters and flows must be testable in isolation |
| Four people, five weeks | One deployable, few moving parts, parallel work per module |

### Traceability to the assignment

Each requirement of the assignment guidelines (v2026-11-10) that shapes the architecture, and where this proposal answers it.

| Requirement | Guidelines | Where it is answered |
|---|---|---|
| Spring Boot (stable) and Java 21 | 1.2 | Decisions 1 to 3, section 5 |
| Web UI; end-to-end tests with Selenium or Playwright | 1.2, T4 | [ADR 0005](adr/0005-react-frontend.md), [ADR 0014](adr/0014-sqa-tools.md) |
| Deployment on a department VM or a cloud provider, reachable by the teaching staff | 1.2 | [ADR 0011](adr/0011-deployment.md), section 12; reachability is an open risk (section 13) |
| Find vehicles by hub and type; book or start immediately; end at a hub; user dashboard | 4.1 | `fleet` and `trips`, section 7. Booking for a period is an open question (section 13) |
| Register vehicles and hubs; lifecycle with activation and deactivation; tickets with an SLA deadline assigned to a technician; operator dashboard | 4.1 | `fleet` and `maintenance`, section 8 |
| Rules of use (maximum duration, hub capacity); business KPIs; technical metrics | 4.1 | `usage_rule`, `backoffice`, Micrometer and Prometheus (section 11). Restricting who may use which vehicles is an open question (section 13) |
| Registration, authentication, role-based access | 4.1 | [ADR 0009](adr/0009-keycloak.md), [ADR 0010](adr/0010-registration-admin-api.md) |
| Deposit and overtime in a payment sandbox | 4.1 | [ADR 0008](adr/0008-stripe-test-mode.md), section 9 |
| Telemetry reflected in vehicle state; low battery blocks booking | 4.1 | `telemetry` and `fleet`, section 8 |
| Simulator in its own container, read through one interface; replacing it changes only the adapter | 4.4 | [ADR 0006](adr/0006-mqtt-integration.md), [ADR 0007](adr/0007-python-simulator.md), section 9 |
| End users report problems | 3.2 | Open question (section 13) |
| Feature branch per story, protected `main`, merges through pull requests | D1 | Working rules in `CLAUDE.md`; `main` is not protected yet (section 13) |
| CI on every push and pull request, with a blocking quality gate | D2, Q1, Q2 | Section 12, [ADR 0014](adr/0014-sqa-tools.md) |
| Production described as code; `main` deploys automatically with representative data | D3, D4 | [ADR 0011](adr/0011-deployment.md), section 12 |
| Dependency vulnerability scanning on every build | Q3 | [ADR 0014](adr/0014-sqa-tools.md) |
| Integration tests separate from unit tests | T3 | [ADR 0003](adr/0003-maven.md), section 11 |
| SLOs checked by a k6 load test with thresholds | T5 | Section 11; the SLOs belong in the Product Specification report |
| Observability: dashboards and alerts on SLOs (valued) | D6 | Prometheus and Grafana, section 11 |

## 2. Decisions

| # | Topic | Decision | Record |
|---|---|---|---|
| 1 | Style | Modular monolith, ports and adapters only at external integrations | [ADR 0001](adr/0001-modular-monolith.md) |
| 2 | Module boundaries | Spring Modulith, with `verify()` as a test and events persisted in PostgreSQL | [ADR 0002](adr/0002-spring-modulith.md) |
| 3 | Build | Maven with wrapper; Surefire, Failsafe, JaCoCo, SonarQube | [ADR 0003](adr/0003-maven.md) |
| 4 | Database | PostgreSQL only, Flyway migrations, Testcontainers | [ADR 0004](adr/0004-postgresql.md) |
| 5 | Frontend | React, Vite and TypeScript, react-i18next for Portuguese and English | [ADR 0005](adr/0005-react-frontend.md) |
| 6 | Vehicle integration | Bidirectional MQTT through Eclipse Mosquitto | [ADR 0006](adr/0006-mqtt-integration.md) |
| 7 | Simulator | Python with paho-mqtt, pytest and coverage reported to SonarQube | [ADR 0007](adr/0007-python-simulator.md) |
| 8 | Payments | Stripe test mode, confirmed server-side, WireMock in tests | [ADR 0008](adr/0008-stripe-test-mode.md) |
| 9 | Authentication | Keycloak OIDC: SPA with Authorization Code and PKCE, backend as resource server | [ADR 0009](adr/0009-keycloak.md) |
| 10 | Guest registration | Own form, backend validates the stay code, then Keycloak Admin API | [ADR 0010](adr/0010-registration-admin-api.md) |
| 11 | Deployment | Staging and production Compose stacks on a university VM, images in GHCR, deploys through a self-hosted runner, promotion on iteration tags | [ADR 0011](adr/0011-deployment.md) |
| 12 | Diagrams | draw.io stored as `.drawio.svg` | [ADR 0012](adr/0012-drawio-diagrams.md) |
| 13 | Pricing | One base price per pass type across the hotel chain | [ADR 0013](adr/0013-chain-base-price.md) |
| 14 | SQA tools | SonarQube Cloud (OSS plan), JaCoCo, Cucumber, Playwright, k6, Xray and per-stack dependency scanning | [ADR 0014](adr/0014-sqa-tools.md) |
| 15 | Centralized logs | Loki, fed by Grafana Alloy from Docker, JSON logs with a trace id per request, viewed in Grafana | [ADR 0015](adr/0015-loki-logs.md) |

## 3. System context

![System context](diagrams/01-system-context.drawio.svg)

Guests, RodaLeve operators and technicians, Marés hotel managers and admins use one web application. Stripe test mode processes payments. The simulator stands in for the e-bikes.

## 4. Containers

![Containers](diagrams/02-containers.drawio.svg)

Every box with the Docker icon is one service in `infra/compose.yaml` and runs as its own container. The web browser and Stripe are not containers.

**RiaRide system**

| Container | Technology | Responsibility |
|---|---|---|
| Reverse proxy and SPA | nginx, static React build | Single public origin, TLS, routes `/api/v1`, `/auth` and `/grafana` |
| Backend | Spring Boot, Java 21 | All business logic, REST API, OAuth2 resource server (components in section 5) |
| PostgreSQL | One server, databases `riaride` and `keycloak` | Durable state |
| Keycloak | OIDC provider | Credentials, login pages, roles; realm exported to the repository |
| Mosquitto | MQTT broker | Telemetry and commands, internal network only |
| Simulator | Python, paho-mqtt | Stands in for the e-bikes: emits telemetry per vehicle, reacts to commands |

**Monitoring (supporting)**

| Container | Technology | Responsibility |
|---|---|---|
| Prometheus | Metrics store | Scrapes the backend's Actuator endpoint; queried by the backoffice for technical metrics |
| Grafana | Dashboards and alerts | Versioned dashboards, SLO alert rules sent by email |

Locally, Prometheus and Grafana run in the same Compose project (`monitoring` profile); on the VM they run in a shared Compose project (`riaride-monitoring`). Either way they sit outside the system boundary: they observe and operate RiaRide, and no guest, operator or hotel flow depends on them. If Prometheus is down, the backoffice shows the technical metrics as unavailable and every other feature keeps working. Dashed arrows in the diagram are monitoring traffic.

Dashboards poll the REST API. A push channel is not justified by the MVP.

## 5. Backend modules

![Backend modules](diagrams/03-backend-modules.drawio.svg)

| Module | Responsibility | Depends on |
|---|---|---|
| `accounts` | Stays, stay codes, guests, link to Keycloak | none |
| `payments` | `PaymentGateway` port, Stripe adapter, charges and refunds | none |
| `telemetry` | `TelemetryReceiver` (inbound), `VehicleCommands` and `VehicleRegistrations` (outbound) ports, MQTT adapter, event history | none |
| `fleet` | Vehicles, hubs, lifecycle, hub capacity, latest vehicle state | `accounts` (`HotelDirectory`, to link a hub to its hotel), `telemetry` |
| `maintenance` | Tickets, SLA deadlines, technician assignment | `accounts` (`TechnicianDirectory`, to check a technician), `fleet`, `telemetry` |
| `passes` | Pass types, base price, usage rules, activation, deposit | `accounts`, `payments`, `maintenance` |
| `trips` | Reservations, trips, overtime | `passes`, `fleet`, `maintenance`, `telemetry`, `payments` |
| `backoffice` | Suggested routes, KPIs, technical metrics | `accounts` (`HotelDirectory`), `fleet` (`HotelFleet`), `trips` (`TripStatistics`), `maintenance` (`RepairHistory`): read-only queries |
| `observability` | The request's trace id (`TraceIds`), added to every problem detail; 503 for a database that cannot be reached; the `riaride_health_up` gauge (RIA-175) | none (`security` uses `TraceIds` for its 401 and 403 answers) |

The Java code of a module reaches another module only through its public API, but some tables keep a database foreign key across modules for integrity: `hub.hotel_id` (fleet) references `hotel.id` (accounts). Changing or dropping a referenced table therefore needs a migration in the referencing module too.

Only a module's top-level package is public. `ApplicationModules.of(...).verify()` runs as a test and fails the build on a cycle or a reach into another module's internals.

### Components inside the backend

![Backend components](diagrams/11-backend-components.drawio.svg)

Requests enter through the REST controllers, protected by Spring Security, and reach the business modules. Modules reach the outside only through the JPA repositories and the three adapters (Keycloak, MQTT, Stripe). Inside, every module has the same four layers:

| Layer | Package | Responsibility |
|---|---|---|
| Controller | `<module>.internal.web` | Receives the request, validates input, maps DTOs |
| Service | `<module>.internal.application` | Runs the use case in a transaction, publishes events |
| Domain | `<module>.internal.domain` | Business rules, with time from an injected `Clock` |
| Repository | `<module>.internal.persistence` | Spring Data JPA over the module's own tables |

Only the module's top-level package (its API, events and DTOs) is public. Event listeners and scheduled jobs sit in `internal` too.

**Communication rule.** A module calls another module's public API for queries and for commands whose result it needs now. A module publishes an event for side effects elsewhere, handled by an `@ApplicationModuleListener` after commit. Spring Modulith stores each publication in PostgreSQL until its listener succeeds, so a crash does not lose a refund or an overtime charge.

*Exception:* `fleet` handles `VehicleTelemetryReceived` with a synchronous `@EventListener` in the telemetry port's transaction. The broker's QoS 1 delivery is the durable queue here: the message is acknowledged only after the reading is stored, so an after-commit listener would add nothing but a window in which an acknowledged reading is lost. `maintenance` handles `VehicleFaultDetected` the same way (RIA-97), for the same reason, and because the messages reach the listener one at a time, which makes the check for a repeated `messageId` reliable.

*Exception:* `passes` handles `StayShortened` and `StayCancelled` from `accounts` (RIA-1147) with a synchronous `@EventListener` in the transaction that changes the stay, so the stay and the pass change together, and a cancellation is refused (rolled back) when the guest bought a pass. A purchase reads the stay again and locks it while it reserves the pass, so neither change is missed.

*Exception:* `passes` handles `TicketResolved` from `maintenance` (RIA-114) with a synchronous `@EventListener` (`TicketResolvedListener`) in the close's transaction, so closing a ticket with damage attributed and marking the pass's deposit as withheld stand or fall together; if the deposit was already settled (or requested for refund), `DepositAlreadySettledException` rolls the close back and answers `409 Conflict` (`Deposit already settled`).

| Event | Published by | Handled by | Effect |
|---|---|---|---|
| `VehicleTelemetryReceived` | `telemetry` | `fleet` | Updates latest vehicle state |
| `VehicleFaultDetected` | `telemetry` | `maintenance`, `fleet`, `trips` | Opens a ticket with an SLA deadline (RIA-97); takes the vehicle out of service (RIA-97); cancels its reservation and links the trip and pass (through `MaintenanceTicketOpened`, RIA-97, RIA-114) |
| `VehicleUnlocked` | `telemetry` | `trips` | Confirms the trip start; for a trip already `FAILED`, sends `LOCK` again |
| `TripEnded` | `trips` | `trips` | Sends `LOCK` at the hub the trip ended at (RIA-55); charges overtime through `payments`, or takes it from the deposit if the charge fails permanently (story 2.3) |
| `MaintenanceTicketOpened` | `maintenance` | `trips` | A ticket was opened (RIA-92, RIA-97, RIA-3830): cancels the bike's active reservation if any, and links the ticket to the reporting guest's trip (`problem_ticket_id`) or the bike's latest `IN_USE`/`ENDED` trip within 24 h (RIA-114) |
| `TicketResolved` | `maintenance` | `passes` | Carries the linked pass, if any, and whether the damage was attributed to the guest. Withholds the deposit, or lets it be refunded |
| `StayShortened` | `accounts` | `passes` | A guest was checked out early (RIA-1147): their open pass ends with the stay, at the end of that day |
| `StayCancelled` | `accounts` | `passes` | A stay is being cancelled (RIA-1147): refused when the guest bought a pass |

`passes` cannot depend on `trips`, because `trips` depends on `passes`. So `trips` tells `passes` when a trip starts, when it ends and when it is settled, through the `passes` public API. A pass that ends (expiry or check-out) during a trip stays `ACTIVE`, so the trip continues (BR8, BR9). The trip's end closes it, in the same transaction, after the trip row is locked (RIA-89). A pass that ends with no trip in progress, or a paid pass never used once the stay has ended, is closed by `EndedPassClosingJob` in `trips`, every minute, so the guest can buy another: a guest holds one open pass at a time. Closing does not refund the deposit: it stays `HELD` until every trip of the pass is settled **and** `maintenance` reports no open ticket linked to the pass. A trip is settled once it has ended and its overtime, if any, is paid or taken from the deposit (section 7), so the deposit cannot be refunded while an overtime charge is still pending. Each settled trip and each `TicketResolved` for the pass make `passes` check again (RIA-114).

**Faults.** Three modules react to `VehicleFaultDetected`, each in its own data. RIA-97 implements the `maintenance` and `fleet` parts through one synchronous listener in `maintenance` (`VehicleFaultListener`, in the telemetry port's transaction): it skips a `messageId` that already has a ticket, calls `fleet`'s `VehicleMaintenance.reportFault`, then saves the ticket through the `TicketOpener` shared with the operator path (source `TELEMETRY`, description `<faultCode>: <description>`, due 24 hours after it opened) and publishes `MaintenanceTicketOpened`, so `trips` cancels the reservation as it does for an operator's ticket. A fault for an unknown or retired vehicle is logged and dropped, with no ticket; `reportFault` does not roll back the shared transaction for those two cases. A fault whose handling fails is retried twice at once; if it still fails after three attempts it is logged with its message id for the operator to open the ticket by hand, and the at-most-once window is a long database outage. `trips` links the ticket to the guest's trip and pass after commit (`TicketTripLinkListener`, RIA-114): by `problem_ticket_id` when a guest reported the fault, or otherwise to the bike's latest `IN_USE` or `ENDED` trip (ignoring `FAILED` unlocks) within 24 hours.

- `maintenance` opens one ticket per fault, identified by the event's `messageId` (stored in `maintenance_ticket.fault_message_id`, unique), so a repeated message opens no second ticket.
- `fleet` moves an `available` or `reserved` vehicle to `maintenance`. A vehicle `in use` keeps its status and is flagged `maintenancePending`; when the trip ends at a hub, `fleet` moves it to `maintenance` instead of `available`.
- `trips` cancels an active reservation for the vehicle. If a trip is in progress, the trip continues, and `trips` attaches the trip and its pass to the ticket through the `maintenance` public API. The call carries the fault's `messageId`, so it works whichever listener runs first.

A ticket the operator opens (RIA-92) follows the same rules without the event: `maintenance` calls the `fleet` public API (`VehicleMaintenance`) in its own transaction, so the ticket and the vehicle's new state are saved together, then publishes `MaintenanceTicketOpened`, and `trips` cancels the reservation after commit. That listener is a `@TransactionalEventListener`; if it is lost, the reservation simply expires at the end of its hold, and the vehicle stays in maintenance because releasing a reservation only changes a `reserved` vehicle.

An operator or admin assigns an open ticket to a technician (RIA-93). Technicians exist only in Keycloak, with the `TECHNICIAN` realm role, so `maintenance` asks the `accounts` public API (`TechnicianDirectory.isTechnician`), whose Keycloak adapter reads the user (unknown or disabled is not a technician) and their effective realm roles with a new service-account token on every check; nothing is copied or cached. That HTTP call runs before the transaction, so no ticket row is locked while Keycloak answers. The service then locks the ticket (`SELECT ... FOR UPDATE`), checks that it is still open and assigns it: two concurrent assignments are serialized and the last one wins. The answer and the technician's list read the bike's code and state through `fleet`'s `VehicleMaintenance.conditions`. `accounts` depends on no other module, so the new dependency adds no cycle. To pick a technician, the operator's screen reads `GET /api/v1/technicians` (`TechnicianDirectory.technicians`): the enabled users with the role given directly or through a group, read from Keycloak on every call. Keycloak lists neither a composite role's users nor the members of a group's subgroups, so a technician whose role comes only from a composite role or a parent group is accepted by the check but not listed; a page of the list that comes back full is logged as possibly cut. Reading a role's users needs `view-realm` on the service client, which also lets it read the realm's settings and roles but not client secrets; a fine-grained permission on the `TECHNICIAN` role would be narrower, and was left out for the MVP.

The technician assigned to a ticket closes it after the repair (RIA-94, `POST /api/v1/tickets/{id}/close`). `CloseTicketService` first locks the bike's row through `fleet`'s `VehicleMaintenance.lock`, then the ticket's (`SELECT ... FOR UPDATE`), checks that the caller, the token's subject, is the ticket's technician (403 otherwise, also for a ticket assigned to nobody) and that the ticket is still open (409), and sets `CLOSED` and `resolved_at`. A close that waited for a concurrent one finds the ticket closed, so the first resolution time, which the time-to-repair KPI uses (RIA-118), is kept. In the same transaction, unless another open ticket of the bike still keeps it out of service, it calls `VehicleMaintenance.returnToService`, which joins the transaction (`MANDATORY`) and applies `Vehicle.returnToService`: a bike in maintenance becomes available at its hub, a bike still on its trip loses its `maintenance_pending` flag, and a bike already in service or retired stays as it is. A bike an operator deactivated (RIA-91) carries `deactivated_by_operator`, so it stays in maintenance after the close: the repair does not undo the operator's decision, and only activating or retiring the bike clears the flag. The bike's lock is what makes the check for other open tickets safe: without it, two technicians closing the bike's last two tickets at the same time would each still see the other ticket open, and the bike would stay in maintenance with no open ticket; and a close running while an operator opens a new ticket would not see it, and would make the bike available with a ticket open. Opening a ticket locks the same row (`reportFault`) before it inserts the ticket, so these changes are applied one after the other (`CloseTicketLockingIT`). Every flow locks the bike's row before a ticket's, so none waits for the other in a cycle. A technician cannot change a bike's state through `PUT /api/v1/vehicles/{id}/status` (operators and admins only, Product Owner after RIA-91): closing the ticket is how they return a bike to service. When a linked ticket is closed with `damageAttributedToGuest: true`, `CloseTicketService` publishes `TicketResolved` in the close's transaction (RIA-114), and `passes`'s synchronous `TicketResolvedListener` marks the pass's deposit to be withheld; if the deposit is already settled or has a refund request in flight, it throws `DepositAlreadySettledException` (mapped to `409 Conflict`, title `Deposit already settled`), rolling back the close.

The close takes an optional resolution note, which the web app asks for in its confirmation dialog (RIA-1145). Closed tickets are listed with their close time and note, the last one closed first: `GET /api/v1/tickets/closed` (operators and admins, every one) and `GET /api/v1/tickets/assigned-to-me/closed` (technicians, their own). Every ticket answer but the one of opening also names the hub the bike is docked at now, or none (a bike on a trip or retired), read through the same `VehicleMaintenance.conditions` call, so `maintenance` still sees only `fleet`'s public types.

A ticket still open when its SLA deadline is reached is out of SLA from that exact moment (RIA-95, Product Owner decision), and the operator sees the mark on the tickets page's list, `GET /api/v1/tickets` (operators and admins; open tickets, earliest deadline first; RIA-120 extends it). `SlaBreachJob`, scheduled every `riaride.maintenance.sla-check-interval` (1 minute), reads the ids of the open tickets not yet marked whose `sla_due_at` is not after now, through V29's partial index, and marks each one in a transaction of its own: it locks the ticket's row, checks again that the ticket is open, unmarked and due, and sets `out_of_sla_at` to the time of the run. A ticket closed in time in the meantime, or marked by a concurrent run (two instances, or a slow run overlapping the next), is left alone, so the first mark is kept (`SlaBreachJobIT`); a ticket that cannot be marked is logged and retried on the next run. The job locks only the ticket's row, never the bike's, so it cannot wait in a cycle with `CloseTicketService`. Closing a ticket at or after its deadline marks it at the close if the job has not yet, so a ticket closed between its deadline and the next run is never counted as resolved in time. The mark is set once and never removed. Every ticket answer carries it as `outOfSla` and `outOfSlaAt`. RIA-95 publishes no event: the acceptance criterion asks for the mark on the dashboard, and nothing would listen yet; the job logs one warning per ticket it marks.

When a technician resolves the ticket, `maintenance` publishes `TicketResolved` with the pass and whether the damage was attributed to the guest. If it was, `passes` withholds the deposit; if not, the deposit is refunded once no other ticket is open. Holding the refund while a ticket is open means a technician who attributes damage days later still finds the deposit there. `maintenance` cannot look up the trip itself: depending on `trips` would close the cycle `trips` → `passes` → `maintenance`.

## 6. Domain and data model

### Domain model

![Domain model](diagrams/10-domain-model.drawio.svg)

The UML class diagram shows the business concepts and their associations, independent of tables and keys. Border colour shows the owning module. A reservation can lead to several trips, because a trip that fails to start leaves the reservation active until it expires. A pass copies its price and deposit from `PassPrice` at purchase.

### Data model

![Data model](diagrams/04-data-model.drawio.svg)

Each table belongs to one module, and code in another module never accesses it directly. The rules with the highest concurrency risk are enforced by the database, not only in code:

| Rule | Mechanism |
|---|---|
| One vehicle in use per pass | Partial unique index on `trip (pass_id)` for active statuses |
| One active reservation per vehicle | Partial unique index on `reservation (vehicle_id)` for active statuses |
| One active reservation per pass | Partial unique index on `reservation (pass_id)` for active statuses |
| Trip ends only at a hub with a free slot | Hub row locked, occupancy checked, trip ended, all in one transaction |
| No duplicate charge | Unique `payment.idempotency_key`, also sent to Stripe |
| No duplicate telemetry | Unique `telemetry_event.message_id` |
| One ticket per reported fault | Unique `maintenance_ticket.fault_message_id` |
| A ticket is assigned to someone at some time, or to nobody | Check constraint: `maintenance_ticket.technician_id` and `assigned_at` are both null or both set |
| A ticket is closed at some time, or open without one | Check constraint: `maintenance_ticket.resolved_at` is set exactly when the status is `CLOSED` |
| A closed ticket was resolved after it opened, by its technician | Check constraints: `resolved_at` not before `opened_at`; a `CLOSED` ticket has a `technician_id` |
| A ticket is marked out of SLA only from its deadline, and by the time it was resolved | Check constraints: `out_of_sla_at` not before `sla_due_at`, and not after `resolved_at` |

A maintenance ticket stores its technician as the Keycloak user id, `maintenance_ticket.technician_id` (`varchar(36)`, like `guest.keycloak_id`, with no foreign key since technicians live in Keycloak), and the time of the assignment, `assigned_at`; both are null until the first assignment (V18, RIA-93). A partial index on `(technician_id, sla_due_at)` for `OPEN` tickets serves the technician's list. The time its technician closed it is `resolved_at`, null while it is open (V20, RIA-94); the time to repair is `resolved_at - opened_at`, computed by the KPIs rather than stored. What the technician wrote about the repair when closing the ticket is `resolution_note` (at most 500 characters, null while open or if nothing was written; V31, RIA-1145). The time the platform marked it out of SLA is `out_of_sla_at`, null while it is within its deadline or if it was resolved in time (V29, RIA-95); the tickets already closed at or after their deadline were marked at their resolution time by the migration. A partial index on `sla_due_at` for `OPEN` tickets not yet marked serves `SlaBreachJob`.

Suggested routes live in `suggested_route`, owned by `backoffice` (V22, RIA-115): a name, the hotel the route starts from and comes back to, and when it was published. Its stops are `route_stop` rows, `(route_id, position)` as the key and the hub as a foreign key to fleet's `hub`, kept in order by `@OrderColumn`; `suggested_route.hotel_id` references accounts' `hotel`. `backoffice` reads hubs through fleet's `HubLookup`, which returns each hub's hotel and the bikes a guest can book there now (available, battery at or above the booking minimum), with two queries whatever the number of routes, and the hotel of a guest's stay through accounts' `GuestDirectory.findStayHotelId`, so a guest sees the routes from their hotel first. The hotel's manager, or an admin, edits and deletes a route (RIA-1149).

Hubs and routes are removed by marking them (`removed_at`, V32 and V33), never by deleting the row. Trips, reservations and the KPIs of past months reference hubs, and the repeatable demo seed, applied again whenever it changes, would insert a deleted row again. The entities leave removed rows out of every query, except the KPIs' list of hotel hubs, so past trips still count; hub names are unique among the hubs that are not removed. A hub is removed only with no bike docked and on no route: `fleet` asks through `HubRouteUsage`, which `backoffice` implements, so the dependency keeps pointing at `fleet`. The removal locks the hub row, and publishing or editing a route locks its hubs in share mode, so neither can slip past the other.

The base price lives in `pass_price`, one row per pass type. `pass` copies the amounts at purchase, so later price changes do not alter past passes. Hotel managers and admins change a price through `PUT /api/v1/pass-prices/{passType}` (RIA-121), from 0.01 EUR to 500.00 EUR, a limit that catches a price typed in euros where cents were meant; the deposit is not changed there. `GET /api/v1/pass-prices` is public, since the landing page shows the cheapest pass before login. A price change never changes what a purchase key is charged: the first attempt with a key stores its quote in `pass_purchase_quote` with the reservation, and a retry with the same key charges the quote, or the amounts of the pending pass it finds, so Stripe gets the same amount with the same idempotency key and replays the first result. The client sends the total it showed (`expectedTotalCents`), and a new key whose total is no longer the price is refused with 409 *Pass price changed* before anything is reserved or charged; a key already quoted ignores it, since refusing that retry would send the guest to a new key and a second charge. Two managers changing the same price at once are not serialized, and the last change wins: unlike a hub's capacity, a price has no rule that depends on other rows. The rules of use live in `usage_rule`, owned by `passes` and set by hotel managers and admins through `GET` and `PUT /api/v1/usage-rules` (RIA-96). There is one set for the whole group, as there is one base price. It holds the maximum trip duration, 3 h until changed. A change never edits a row: it adds one that applies from the moment it is made. Overtime uses the rule in force when the trip started (`UsageRules.maxTripDurationAt`), so a change during a trip, or between a failed charge and its retry, never changes what the trip is charged. The other thresholds are still configuration and can move to `usage_rule` the same way: reservation hold (15 min), minimum battery (20 %), overtime price per 15 min (2.00 EUR) and grace period (0). Hub capacity is a column of `hub`: hotel managers change it for their own hotel's hubs and for tourist spots, and admins for any hub (`PUT /api/v1/hubs/{id}/capacity`). The change locks the hub row, as ending a trip there does, and is refused if the bikes already docked would not fit. A capacity equal to them leaves the hub full.

### Tables and migrations today

The diagram above is the target model. This is what the migrations on `dev` create, so the two can be compared. Flyway owns the schema: the backend applies the migrations when it starts, and Hibernate only validates the tables against the entities (`ddl-auto: validate`). Tests run the same migrations on PostgreSQL in Testcontainers, never on an in-memory database (QA Manual, section 5.2).

| Table | Module | Migration | Rules the database enforces |
|---|---|---|---|
| `hotel` | `accounts` | V1 | Unique name; the three Marés hotels are seeded with fixed ids, carried in the `hotel_id` token claim |
| `stay` | `accounts` | V1, V34 | Unique stay code; check-out after check-in, or on it after an early check-out; status `ACTIVE`, `CHECKED_OUT` or `CANCELLED` |
| `guest` | `accounts` | V2 | One account per stay, per email and per Keycloak id; locale `pt` or `en`. `stay_id` is the account's current stay: a returning guest replaces it after it ends (RIA-1142) |
| `hub` | `fleet` | V3 | Unique name; a hotel hub has a hotel and a tourist spot none; capacity at least 1 |
| `pass_price` | `passes` | V4 | One row per pass type, seeded; positive amounts |
| `pass_purchase_quote` | `passes` | V23 | The pass type and amounts quoted the first time a purchase key was used; id is the pass id the key gives; kept when a pending pass is released |
| `pass` | `passes` | V4, V11, V25, V26 | One open pass per guest (partial unique index); an active pass has an expiry; `stay_ends_at` kept at purchase; `deposit_status` `HELD`, `REFUNDED`, `WITHHELD` or `REFUND_FAILED`, `deposit_refunded_cents` once settled, and `deposit_refund_requested_at`, the first refund request (RIA-114) |
| `payment` | `payments` | V4, V12, V24 | Unique idempotency key; kind `PURCHASE`, `OVERTIME` or `DEPOSIT_REFUND`; status `SUCCEEDED` or `FAILED`; a provider reference unless the charge or refund failed |
| `vehicle` | `fleet` | V5, V6, V15, V21, V30 | Code unique regardless of case; battery 0 to 100; only a vehicle in use can be flagged `maintenance_pending`; only a vehicle in maintenance can be flagged `deactivated_by_operator`; lock state `LOCKED` or `UNLOCKED`; latitude -90 to 90 and longitude -180 to 180 |
| `reservation` | `trips` | V7, V8, V16 | One active reservation per vehicle and per pass (partial unique indexes); status `ACTIVE`, `USED`, `EXPIRED` or `CANCELLED` |
| `trip` | `trips` | V7, V10, V27 | One trip in progress per pass (partial unique index); an ended trip has an end time, an end hub and, from RIA-114, the overtime due (`overtime_cents`) |
| `event_publication` | Spring Modulith | V13 | The library's own table: each event until its listener succeeds (the overtime charge, RIA-88) |
| `maintenance_ticket` | `maintenance` | V14, V18, V20, V28, V29, V31, V35 | The vehicle exists; a description that is not blank; the SLA deadline after the opening; status `OPEN` or `CLOSED`; a technician and an assignment time both set or both null; a resolution time exactly when closed, not before the opening, and only with a technician; source `OPERATOR` or `TELEMETRY`, a fault message id exactly when `TELEMETRY`, a fault code always set when `TELEMETRY` and optionally `BATTERY` when `OPERATOR`; `battery_swapped` only when closed and `fault_code = 'BATTERY'` (RIA-3822); an out-of-SLA mark not before the deadline and not after the resolution |
| `usage_rule` | `passes` | V17 | One rule per moment it takes effect (unique `effective_from`); maximum trip duration 15 min to 24 h; 3 h seeded |

A pull request that adds or changes a table adds or changes its row here. The target model's `telemetry_event` belongs to a story not started yet. Until it exists, `vehicle` keeps the id of the last telemetry message it applied (`last_telemetry_message_id`), which is enough to ignore a QoS 1 redelivery; an older message is caught by its timestamp (RIA-58).

### Migration rules

- **Name.** `V<n>__<module>_<change>.sql`, where the module owns the table, for example `V10__trips_trip_ended.sql`. Tables owned by a library keep the library's name (`event_publication`, Spring Modulith). `MigrationFilesTest` checks the names and that no version is used twice.
- **Never edit a merged migration.** Flyway stores a checksum per migration and refuses to start when one changes. A fix to a merged migration is a new migration.
- **Numbering across pull requests.** A pull request takes the next free number on `dev` when it adds a migration. Flyway refuses a migration older than one already applied (`outOfOrder` is off), so when another pull request merges first with the same or a higher number, the one merging second renumbers its migrations above the highest on `dev` before it merges, and says so in its description. A pull request stacked on another numbers after it. Gaps are allowed: V9 was left free for RIA-87, which then became V11.
- **Data in migrations.** A migration that adds a `NOT NULL` column fills it for existing rows first (V11 does this for `stay_ends_at`). Migrations seed only the reference data every environment needs: the hotels and the base prices. Representative demo data comes from a separate seed profile (I4).
- **Local databases.** A database that applied a migration which was then renumbered or changed before merging no longer validates. `docker compose -f infra/compose.yaml down -v` recreates it. A copy that a file sync leaves next to a migration (`V1__accounts_hotel_and_stay 2.sql`, from Finder or iCloud) fails `MigrationFilesTest`: delete it, and run `./mvnw clean` if it reached `target/classes`.

## 7. Key flows

### Registration

![Registration](diagrams/05-seq-registration.drawio.svg)

The stay-code rule stays in `accounts`, covered by our tests. If the local insert fails after Keycloak created the user, the backend deletes that user.

### Booking and starting a trip

![Book and start](diagrams/06-seq-book-start-trip.drawio.svg)

Starting immediately creates a reservation first, so there is one code path. A scheduled job expires reservations; the database condition makes it safe to rerun. A trip stays `STARTING` until telemetry confirms the unlock. Without confirmation before the timeout, the trip is `FAILED`, `trips` sends `LOCK` in case the vehicle did unlock, the pass stays inactive, and the reservation remains until it expires. If a `VehicleUnlocked` arrives later for that `FAILED` trip, `trips` sends `LOCK` again, so a vehicle is never left unlocked with no trip recorded. Because a pass holds at most one active reservation, the guest can retry on the same reservation or cancel it.

*Implemented so far (RIA-54):* `POST /api/v1/trips` starts a trip now and answers `202` with the trip's `Location`; `GET /api/v1/trips/{id}` lets the guest follow it from `STARTING` to `IN_USE` or `FAILED`. The rules it settles:

- **The 30-second boundary.** A trip still `STARTING` exactly 30 s after the request has failed: at 29 s it is starting, at 30 s and 31 s it is `FAILED` (BR13, `riaride.trips.unlock-timeout`). The timeout counts when the platform handles the `UNLOCKED` reading, not when the vehicle emitted it, so a reading delayed past 30 s fails the trip and sends `LOCK` instead of starting it. `UnlockTimeoutJob` fails overdue starts every 5 s, each in its own transaction, under the trip's row lock, so it never races the unlock confirmation.
- **Retry after a failed start.** The failed trip leaves the reservation `ACTIVE` and the bike `RESERVED` (15 minutes, BR11). A retry on the same bike reuses that reservation without asking `fleet` again; another bike is refused (`409 Reservation held for another bike`) while the reservation is held. At `expires_at` the reservation becomes `EXPIRED` and the bike `AVAILABLE` again: `ReservationExpiryJob` does it every 30 s (skipping a reservation whose trip is still `STARTING`), and the guest's next start does it at once. A confirmed unlock whose bike is no longer `RESERVED`, or whose pass can no longer take a trip, fails the trip and sends `LOCK` instead of starting it. Bike codes are matched regardless of case.
- **`UNLOCK` after commit.** `UNLOCK` and `LOCK` are sent only after the transaction that decided them commits, so the simulator's answer can never arrive before the trip is stored, and a rolled-back start never unlocks a bike. Sending waits at most 2 s for the broker's acknowledgement and never fails the request: a lost `UNLOCK` makes the trip time out.
- **Telemetry from before the request is ignored.** An `UNLOCKED` reading emitted more than one minute (the allowed clock skew) before the trip was requested, such as a redelivered QoS 1 message, does not confirm it. A repeated `UNLOCKED` for a trip in use changes nothing, so the pass is activated once (BR4).
- **Pass expiry.** The confirmed unlock of the first trip activates the pass and sets `expires_at`: 24 h later for a 1-day pass, 72 h for a 3-day pass, but never after the end of the stay, which is also when a stay pass ends. The stay ends at midnight after the check-out day in Vila Ria; the pass stores it as `stay_ends_at` at purchase (Product Owner decisions, RIA-87). A pass that was never used cannot start a trip after that time either.
- **Concurrent starts.** The database allows one active reservation per bike and per pass and one trip in progress per pass (partial unique indexes), and the vehicle row is locked while it is reserved, so of two parallel starts exactly one succeeds and the other gets a `409` problem detail. Telemetry locks the vehicle row too, so a battery reading cannot write back a status that a start has just changed.

*Implemented so far (RIA-90):* `POST /api/v1/reservations` with a `vehicleCode` books an available bike in advance and answers `201` with the booking's `Location`; `GET /api/v1/reservations/{id}` lets the guest follow it from `ACTIVE` to `USED` or `EXPIRED`. The rules it settles:

- **The 15-minute hold (BR11).** The bike becomes `RESERVED` and the booking expires at `expiresAt`, 15 minutes later (`riaride.trips.reservation-hold`). Booking does not activate the pass (BR4). `ReservationExpiryJob` expires an unused booking and the bike is `AVAILABLE` again; a guest's next booking or start does it at once.
- **Using the booking.** `POST /api/v1/trips` with the booked bike starts the trip from the booking, with no second reservation; another bike is refused (`409 Reservation held for another bike`) while it is held.
- **One bike per pass (BR6).** A pass with a trip in progress (`409 Trip already in progress`) or a booking still held (`409 Booking already held`) cannot book. Two bookings of the same bike are settled by the vehicle row lock; two bookings for the same pass at once by `uq_reservation_active_per_pass`, whose violation gets the same `409 Booking already held`.
- **Battery (BR12).** A bike below 20 % is refused with `409 Bike not available`, like a start.
- **Not yet.** A guest cannot cancel a booking before it expires; that would need a `CANCELLED` status.

### Ending a trip

![End trip](diagrams/07-seq-end-trip-overtime.drawio.svg)

A hub without a free slot rejects the end of the trip. The response lists the nearest hubs that have a free slot, ordered by straight-line distance from the hub's `position`, and the trip continues.

*Implemented so far (RIA-55):* `POST /api/v1/trips/{id}/end` with a `hubId` ends the guest's trip in use and answers `200` with the trip `ENDED`, its `endedAt` and its `endHubId`. The rules it settles:

- **Free slot (BR10).** The hub takes the bike while its docked bikes are fewer than its capacity. A full hub answers `409 Hub full`, the trip stays `IN_USE` and the bike stays in use. The problem detail's `nearbyHubs` member lists at most three other hubs with a free slot, nearest first by great-circle (haversine) distance from the full hub, each with its `hubId`, `name`, `freeSlots` and `distanceMeters`. Those suggestions are read without locks; the guest's next request checks the chosen hub again.
- **Locks.** `fleet` locks the vehicle row and then the hub row, and `trips` then locks the trip row. Telemetry locks the vehicle before the trip too, so a reading of the same bike never deadlocks with the end, and two ends at a hub with one free slot take it one after the other: one gets `200`, the other `409`.
- **Who and when.** Only the guest's own trip is found (`404 Trip not found` otherwise), and only a trip `IN_USE` ends (`409 Trip not in progress` for one starting, failed or already ended). The guest can end it after the stay has ended, since a bike still out at check-out has to come back (BR9).
- **`LOCK` after commit.** The bike is docked `AVAILABLE` at the hub in the same transaction, and `LOCK` with that `hubId` is sent once it commits. An `UNLOCKED` reading sent during the ride and handled after the end changes nothing. One emitted more than a minute (the allowed clock skew) after the end was not sent during the ride: the bike was unlocked with no trip, so it is sent `LOCK` at that hub again and a warning is logged (RIA-1134). The bike's lock state is unknown from the end until its next reading.
- **Settled trips.** `passes` learns that the trips of a closed pass are settled from `DepositRefundJob` (RIA-114, section 7).

*Implemented so far (RIA-88):* once the end commits, `OvertimeChargeListener` (an `@ApplicationModuleListener`) computes the overtime from the trip's start and end and the pass's `expires_at` and `stay_ends_at`, and `payments` charges it off-session to the card saved with the purchase, with the idempotency key `trip-<id>:overtime`. The charge is recorded as a `payment` row of kind `OVERTIME`, `SUCCEEDED` or, when refused for good, `FAILED` without a provider reference. The price, the grace period and the 3 h limit are in `riaride.trips.overtime`. Only `@ApplicationModuleListener` listeners are kept in the event publication registry (`spring.modulith.events.registry-trigger-annotation`, table `event_publication`), so the bike commands are never resent. The listener runs outside a transaction, so the call to Stripe holds no database connection. `OvertimeRetryJob` resubmits overtime charges that failed for now after 1, 2, 4 and 8 minutes, up to 5 attempts. When the last attempt fails too, the charge is recorded as a `FAILED` payment and its publication is deleted, since Spring Modulith reads failed publications oldest first and exhausted ones would crowd out newer charges. A publication left published or processing by a crash or restart is marked failed after 5 minutes (`spring.modulith.events.staleness`), and a completed one is deleted (`completion-mode: delete`). A refused or abandoned charge is taken from the deposit (RIA-114, below); showing it on the operator dashboard is still to come.

Overtime is the time beyond the earliest of three limits: maximum trip duration, pass expiry, and check-out. The time beyond the grace period is charged per started 15-minute block: 2.00 EUR per block, with no grace period (Product Owner decisions, RIA-88), so 3 h 20 min is 2 blocks. Charging happens after commit, so a Stripe outage does not block the guest from ending a trip.

The `PaymentGateway` port reports a failed charge as transient (network error, Stripe 5xx, rate limit, or Stripe refusing the backend's own API key) or permanent (card declined, `authentication_required`). Spring Modulith keeps a failed publication as incomplete but does not retry it on its own, so a scheduled job in `trips` resubmits incomplete overtime publications with backoff, up to a maximum number of attempts. A permanent failure, or the last failed attempt, is final: the `payment` row is `FAILED`, `trips` asks `passes` to take the overtime from the deposit, which is still held because the trip is not settled yet, and the case appears on the operator dashboard. Only then is the trip settled.

*Implemented so far (RIA-114):* `DepositRefundJob` in `trips` runs every minute (`riaride.trips.deposit-refund-check-interval`). For each closed pass whose deposit is still `HELD` (`PassDeposits.findClosedPassesWithHeldDeposit`), it checks every trip of the pass: a trip that never started has nothing to settle; one still starting or in use, or whose overtime is still being charged (no `payment` row yet for `trip-<id>:overtime`), keeps the deposit held until a later run. Whether a trip had overtime is the amount it recorded when it ended (`trip.overtime_cents`, set by `EndTripService` with the settings in force then), not what today's settings would compute; `OvertimeChargeListener` charges that same amount. Only a trip that ended before the column existed is computed again. Once all are settled, it sums the overtime left unpaid, the amounts of the `FAILED` payments as recorded (`OvertimeCharges.recordedOf`), not recomputed from today's overtime rules, and calls `PassDeposits.settleDeposit`. A trip whose overtime is still not recorded an hour after it ended is logged as a warning, since its deposit would otherwise stay held unseen. `passes` refunds the deposit less that amount (Product Owner, 3 December), or withholds it when the unpaid overtime takes all of it. The refund goes through `payments` (`DepositRefunds`) against the purchase's PaymentIntent, with the idempotency key `pass-<id>:deposit`, outside any transaction; the pass is then locked and its outcome recorded, if no other run recorded one first. A refund that fails for now leaves the deposit `HELD`, so the next run tries again with the same key and Stripe never refunds twice. Stripe honours a key for about 24 hours, so the time of the first request is kept (`deposit_refund_requested_at`) and the retries stop 12 hours after it: the deposit is then `REFUND_FAILED`, for manual follow-up, unless the ledger already recorded the refund; one refused for good is recorded as a `FAILED` `DEPOSIT_REFUND` payment and the deposit as `REFUND_FAILED`, for manual follow-up. A refund Stripe leaves pending is recorded as made: there is no webhook in the MVP to learn that it failed later, an accepted risk in test mode, where refunds succeed at once. Damage attributed to the guest (`TicketResolved`) does not hold the deposit yet: tickets are not linked to a pass until RIA-97, and its scenario is tagged `@wip`. A closed pass is not the guest's current pass, so the guest sees the refund once the pass history is shown (RIA-117).

### Service KPIs

*Implemented so far (RIA-122):* `GET /api/v1/kpis` shows a hotel manager their hotel's KPIs for a calendar month in Lisbon time, last month by default, and an admin every hotel's. The manager can choose a past month or the current one (RIA-1151); the current month is computed up to now, over the days begun so far, and a month that has not started is refused. `backoffice` reads the other modules through read-only public queries and computes the KPIs in `KpiCalculator`, with no table of its own:

| KPI | Per hotel, for the month (Product Owner decision, RIA-127) |
|---|---|
| Utilization | Trip time of the trips that started at the hotel's hubs in the month (the whole trip, even past the month's end) over the time the bikes spent at the hotel's hubs during the month, from the month's start or from `vehicle.created_at` for a bike registered during it |
| Availability against the SLA | Share of the tickets closed in the month that were closed by their deadline (`resolved_at <= sla_due_at`, 24 h after opening; RIA-92); a ticket counts for the hotel whose hub the bike was at when the ticket was opened |
| Trips per day | Trips that started at the hotel's hubs in the month (ended or still in use) over the month's days |
| Average time to repair | Mean of `resolved_at − opened_at` of the tickets closed in the month |

Each value is rounded to one decimal, half up; an empty month gives zero for all four, never an error. The response also carries the number of trips. A trip counts for the hotel of the hub it started at (`trip.hub_id`), so a trip that starts at a tourist spot counts for no hotel, wherever it ends. A bike counts for the hotel of the hub where it was at each moment, rebuilt from its trips (RIA-1130): it is at the start hub of its first trip until then (at its current hub if it has made none), moves to a trip's end hub when the trip ends, and counts for the hub it left while it is ridden. A month already closed therefore keeps its values when a bike later moves to another hotel, and a bike's month is split between the hotels it was at. A retired or deactivated bike is still left out of every month, since its status has no history.

## 8. Vehicle lifecycle

![Vehicle lifecycle](diagrams/08-vehicle-lifecycle.drawio.svg)

Battery below 20 % blocks booking without changing the status. A fault during a trip opens a ticket immediately, and the vehicle moves to `maintenance` when the trip ends (see **Faults** in section 5). Closing the last open ticket of a vehicle in `maintenance` makes it `available` again; closing it while the vehicle is still on its trip clears the flag, so the trip's end makes it `available` (RIA-94, section 5).

## 9. Integration contracts

**MQTT.** Both directions use QoS 1, so consumers must tolerate duplicates.

| Topic | Direction | Content |
|---|---|---|
| `riaride/vehicles/{id}/telemetry` | Simulator to platform | Battery, position or hub, lock state |
| `riaride/vehicles/{id}/events` | Simulator to platform | Fault events |
| `riaride/vehicles/{id}/commands` | Platform to simulator | `UNLOCK`, `LOCK`, `SWAP_BATTERY` (RIA-3822) |

*Battery swap command (RIA-3822):* `VehicleBatterySwapAnnouncer` sends `SWAP_BATTERY` after the swap transaction commits, fire-and-forget like `UNLOCK` and `LOCK` (ADR 0006). `Vehicle.swapBattery` advances `lastTelemetryAt` to the swap time so in-flight low-battery readings emitted before the swap are ignored. If the broker is unreachable or times out at commit time, the command is logged and dropped; the simulator's next reading after the swap timestamp may overwrite the 100 % battery until the simulator charges or another swap runs (leaving the bike safely unbookable under BR12).
| `riaride/vehicles/{id}/registration` | Platform to simulator | Retained: the vehicles that exist and where each one is |
| `riaride/simulator/status` | Simulator to platform | Retained status and last will, marks telemetry as stale |

```json
{
  "messageId": "6f1c2a10-52b4-4a8e-9a31-1f0f7a1d9c11",
  "emittedAt": "2026-11-20T10:15:30Z",
  "batteryPct": 74,
  "lockState": "UNLOCKED",
  "hubId": null,
  "position": { "lat": 40.64, "lon": -8.65 }
}
```

The consumer ignores a repeated `messageId` on both topics. Only telemetry is also checked for staleness: a telemetry message older than the vehicle's last state is ignored. Fault events are never dropped as stale, because MQTT does not order messages across topics, so a fault can arrive after a later telemetry message. Replacing the simulator means replacing the adapter in `telemetry`, with no change to the ports or to other modules: the new adapter parses its own messages into a `TelemetryReading`, calls `TelemetryReceiver`, and implements `VehicleCommands` (RIA-61). The receiver owns the transaction and publishes the module's events, including `VehicleUnlocked` for an UNLOCKED reading, so no business rule lives in an adapter. `TelemetryAdapterBoundaryTests` (ArchUnit) fails the build if any code outside `telemetry.internal.mqtt` uses Paho or the simulator's message formats, or if the adapter publishes events itself. A replacement simulator that stays on MQTT only has to meet the schemas in `contracts/mqtt/`.

The message formats are the JSON Schemas in [`contracts/mqtt/`](../../contracts/mqtt/), shared by the simulator and the backend adapter (RIA-58). Agreed for both sides:

- `{id}` in the topics is the vehicle code (`vehicle.code`, for example `EB-101`), not the platform's vehicle id: the code is what an operator registers and what the simulator knows.
- `hubId` is the platform's hub id, so the simulator's demo fleet uses the same hub ids as the platform's seed data.
- The platform announces its vehicles on the registration topic (`vehicle-registration.schema.json`, RIA-1143), so a bike registered through the platform is simulated too: `fleet` calls the `VehicleRegistrations` port after a registration commits, and for every vehicle that is not retired when the platform starts. The adapter publishes each one retained, and publishes all of them again on every connection, because the broker keeps nothing across a restart. The message carries the hub (null while the vehicle is ridden) and a position, so the simulator also learns hubs that its fleet file does not have. A vehicle the simulator already knows keeps its state. Retiring a vehicle sends nothing: its readings change no business state, and it is left out of the next startup.
- `hubId` is optional on `LOCK`. Without it, or with a hub the simulator does not know, the vehicle locks where it is and its telemetry reports `hubId: null`.
- Every command carries `emittedAt`. The simulator ignores a command older than 30 s, the unlock timeout (BR13), so an `UNLOCK` the platform already gave up on is not applied when the simulator reconnects and the broker delivers the commands it kept.

*Implemented so far (RIA-59, RIA-58, RIA-97):* the MQTT adapter (`telemetry.internal.mqtt`) subscribes to `riaride/vehicles/+/telemetry` and, since RIA-97, to `riaride/vehicles/+/events` with QoS 1 and a kept session. `FaultMessageMapper` maps a fault message (`fault-event.schema.json`) to a `FaultReport`, and the port's `receiveFault` publishes `VehicleFaultDetected` in one transaction (an invalid fault message is logged with its topic only and dropped, as for telemetry). For telemetry, the adapter maps each message to a `TelemetryReading` and hands it to the `TelemetryReceiver` port, which publishes it as `VehicleTelemetryReceived` in one transaction. `fleet` stores the battery, lock state, position and the hub the simulator reports (`vehicle.reported_hub_id`), and `GET /api/v1/hubs/{hubId}/vehicles` marks each vehicle `bookable` by BR12. A bike whose latest reading says `UNLOCKED` (RIA-1134), or names another hub than the one it is docked at (RIA-1135), is not bookable, since it may no longer be at its hub, until a reading says otherwise. A docked bike that reports itself locked at another hub (for example after the simulator restarted with its own fleet file) is sent `LOCK` with the hub the platform has it at, which docks it there in the simulator, so its next reading names that hub and it is offered again; a reserved bike is left alone, as it is about to be unlocked for its trip. `GET /api/v1/vehicles`, for operators and admins only, gives each bike's lock state, reported hub and the time of its latest reading, and the fleet page flags a bike that reports another hub. Telemetry never changes the vehicle's status or `hub_id`: those belong to bookings and trips, and hub capacity (BR10) counts `hub_id`, so a wrong or unknown hub in a reading cannot fill or free a slot. A reading with the `messageId` the vehicle last applied, older than its last reading, or more than a minute ahead of the server clock is ignored. The adapter also requires the message and hub ids to be UUIDs, stricter than the schema for `hubId`, because the platform stores them as such; these checks stay in the adapter, not in the port. The subscription runs off Paho's callback thread, so the backlog the broker sends on reconnection cannot block it. A message that is not a valid reading, or whose handling fails, is logged without its payload and dropped, so it is never redelivered in a loop. Both sides test the contract: the simulator's tests validate its messages against the schemas, and the adapter's tests validate their telemetry fixture against `telemetry.schema.json`. The backend connects with `MQTT_URL`, `MQTT_USERNAME` and `MQTT_PASSWORD`; in production the broker must require credentials, use TLS on any network other than the internal one, and limit the backend's ACLs to subscribing to `riaride/vehicles/+/telemetry` and `riaride/vehicles/+/events` and publishing to `riaride/vehicles/+/commands` (RIA-54) and `riaride/vehicles/+/registration` (RIA-1143).

**Payments.** `PaymentGateway` offers charge and refund operations in domain terms, each with an idempotency key. The Stripe adapter confirms PaymentIntents server-side with test payment methods. At purchase it creates a Stripe Customer and confirms the PaymentIntent with `setup_future_usage=off_session`, which saves the payment method. Overtime is charged off-session to that Customer and payment method, which the adapter reads from the purchase payment's `provider_ref`, so no other module stores Stripe identifiers. The MVP needs no webhooks.

**REST.** Versioned under `/api/v1`, documented with OpenAPI, from which the frontend client is generated. Errors use RFC 9457 Problem Details. Request bodies are strict for the whole API: a JSON number with a fraction in a whole-number field is rejected with a 400 (`spring.jackson.deserialization.accept-float-as-int: false`), so `1.5` and `1.0` are both refused instead of being truncated. A number for an enum field is also a 400 (`spring.jackson.datatype.enum.fail-on-numbers-for-enums: true`), instead of being read as the enum's ordinal.

## 10. Security

- The SPA uses Authorization Code with PKCE through keycloak-js and keeps tokens in memory. The backend validates JWTs against Keycloak's JWKS and authorizes by role.
- A token is valid until it expires (5 minutes plus 60 s of clock skew), so a role change or a deactivation reaches the other endpoints only then; the refresh token and a new login are refused at once. Account administration does not wait: it reads the caller's current roles and status from Keycloak on every request and refuses a caller who is no longer an active admin (RIA-4181). The delay on the other endpoints is accepted pending the Product Owner's decision (RIA-4182).
- The only public port is 443. Mosquitto, PostgreSQL, Prometheus and the backend are reachable only inside the Compose network, and Mosquitto requires credentials. Grafana is reached only through nginx, with its own login.
- The Stripe test key, Keycloak client secret, and database and MQTT credentials live in GitHub Secrets and a host-only `.env` file.
- The password in the registration request is never stored by the backend or written to logs.
- Seed data is synthetic.

## 11. Testability

| Test type | Where it applies |
|---|---|
| Unit | Overtime calculation, pass rules, lifecycle transitions; pytest for the simulator |
| Module | `verify()` and `@ApplicationModuleTest` per module, including event flows |
| Integration (Failsafe) | API and persistence with Testcontainers; MQTT adapter against Mosquitto; Stripe adapter against WireMock; Keycloak adapter against a Keycloak container |
| BDD | Cucumber scenarios for core stories against the REST API |
| E2E | Playwright against the Compose stack, not on every build |
| Load | k6 on the book-and-start flow, against the SLOs in the Product Specification report |

Technical metrics follow the QA Manual (section 4.3). Spring Boot Actuator and Micrometer expose them in Prometheus format on the management port (9081), which Compose never publishes: API latency and error rate per endpoint, JVM memory, GC, threads, CPU, the Hikari pool, and `riaride_health_up`, the health status of the backend and of each external service it needs (database, Keycloak, MQTT). The public port keeps only `/actuator/health`, with the status and no details, for the container health checks. The `backoffice` module computes the hotel manager's technical metrics from its own Micrometer timers (RIA-123).

The backend logs one JSON object per line in the containers, and Micrometer Tracing gives each request a trace id, which is on every log line and in every problem detail. With the `monitoring` profile of `infra/compose.yaml`, Prometheus scrapes the backend, Grafana Alloy sends the containers' logs to Loki ([ADR 0015](adr/0015-loki-logs.md)), and Grafana shows the "RiaRide deployment" dashboard, provisioned from `infra/monitoring/grafana/` next to the *RiaRide technical metrics* dashboard (RIA-123) (RIA-175, `infra/README.md`). Grafana evaluates an alert rule on each SLO and emails the team (RIA-143, QA Manual 4.3). On the VM, a single shared `riaride-monitoring` stack watches both staging and production (each environment gets scraped and alerted once deployed with `file_sd_configs`).

## 12. Deployment and delivery

![Deployment](diagrams/09-deployment.drawio.svg)

A merge to `main` builds and tests in GitHub Actions, scans the images with Trivy and pushes them to GHCR. A self-hosted runner on the VM deploys them to the staging stack with `docker compose pull` and `up`. An iteration tag promotes the same images to the production stack after a manual approval ([ADR 0011](adr/0011-deployment.md)). Migrations run when the backend starts. Representative data comes from a seed profile.

Planned repository layout:

```text
backend/    Maven project, one package per module
frontend/   React application
simulator/  Python service
infra/      compose.yaml, nginx, Mosquitto configuration, Keycloak realm export, Prometheus and Grafana provisioning
docs/       Reports and this proposal
```

## 13. Risks and open questions

| Item | Impact | Owner |
|---|---|---|
| The guidelines ask to "book a vehicle for a period", but a reservation only holds a vehicle for 15 min | Future bookings would need `startsAt` and `endsAt` on `Reservation` and an overlap check per vehicle and per pass, replacing the one-active-reservation-per-pass index | Product Owner |
| The guidelines list "who may use which vehicles" as a rule of use, which is not modelled | Could be allowed vehicle types per pass type, kept in `usage_rule` | Product Owner |
| The guidelines list end users reporting problems, which has no flow | Could be a guest-sourced ticket opened through the `maintenance` public API | Product Owner |
| University VM availability, and public reachability for the teaching staff | Deploys use a self-hosted runner, so inbound access from GitHub is not needed; teaching staff access must still be confirmed | DevOps Master |
| Memory: each stack, including Prometheus and Grafana, is estimated at about 4 GB, and staging and production share the VM | Keycloak and the JVM may need limits; monitoring is shared, and Release keeps stopping staging (`stop-staging`) until both stacks are shown to fit. The `monitoring` profile (Prometheus, Loki, Alloy, Grafana) uses about 310 MiB in the local stack ([evidence](../reports/qa-manual/evidence/ria-175-database-down.md)) and is deployed once, as its own Compose project, for both environments: the caps add about 1.1 GB in total (Grafana 512 MB: it uses about 330 MiB and did not start under 192 MB, RIA-143) on a 3.7 GB VM. Measure `docker stats --no-stream` on the VM before removing `stop-staging`. Measured on staging: to do | DevOps Master |
| Deposit amount is provisional (50 EUR, RIA-52) | Configurable, value needed for seed data | Product Owner |
| Epic 8 in the team document still mentions per-hotel prices | Contradicts decision 13 | Product Owner |
| Exact versions of Spring Boot, Spring Modulith and Keycloak | Pinned in the walking skeleton | DevOps Master |
| SonarQube Cloud OSS plan: the organization's plan and the gate on a real pull request are to be confirmed | The repository must stay public; otherwise the fallback is SonarQube Server Developer Edition ([ADR 0014](adr/0014-sqa-tools.md)) | QA Engineer |
| `main` is not protected yet | A pull request can be merged without approval or a passing quality gate | DevOps Master |
