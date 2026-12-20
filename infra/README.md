# Infrastructure

Docker Compose for the local development stack. By default it runs the infrastructure (PostgreSQL, Keycloak and Mosquitto), so the backend and frontend can run from the IDE. Two profiles add the rest of the platform in containers: `app` (backend and frontend) and `sim` (vehicle simulator). A third, `monitoring`, adds Prometheus, Grafana, Loki and Alloy ("Monitoring" below; architecture, section 4).

## Start

```sh
cp infra/.env.example infra/.env        # set every password; infra/.env is git-ignored
docker compose -f infra/compose.yaml up -d
infra/keycloak/create-dev-users.sh      # synthetic users and a dev-only client, idempotent
```

The whole platform in containers (builds the images first):

```sh
docker compose -f infra/compose.yaml --profile app --profile sim up -d --build
docker compose -f infra/compose.yaml ps    # every service should become "healthy"
```

Pass the same profiles to `down`, or the profile services keep running.

| Service | Address | Notes |
|---|---|---|
| PostgreSQL | `localhost:5432` | Databases `riaride` (backend, owner `riaride`) and `keycloak` |
| Keycloak | `http://localhost:8180` | Realm `riaride`; admin console with `KEYCLOAK_ADMIN_*` from `.env` |
| Mosquitto | `localhost:1883` | MQTT broker for the simulator (ADR 0006); anonymous access, local stack only. Watch with `docker compose -f infra/compose.yaml exec mosquitto mosquitto_sub -t 'riaride/#' -v` |
| Backend (`app`) | `http://localhost:8080` | Health at `/actuator/health` (status only). Actuator's management port, 9081, is not published |
| Frontend (`app`) | `http://localhost:8081` | nginx; forwards `/api/v1` to the backend |
| Prometheus (`monitoring`) | `http://localhost:9090` | Scrapes the backend's `/actuator/prometheus` on port 9081 every 15 s |
| Grafana (`monitoring`) | `http://localhost:3000` | Dashboards *RiaRide technical metrics* and *RiaRide deployment*; anonymous viewers, admin password `GRAFANA_ADMIN_PASSWORD` |
| Simulator (`sim`) | none | Publishes the demo fleet and the registered bikes over MQTT to `mosquitto:1883` ([`simulator/README.md`](../simulator/README.md)) |

Ports bind to `127.0.0.1` only. Set `POSTGRES_PORT`, `KEYCLOAK_PORT`, `MQTT_PORT`, `BACKEND_PORT` or `FRONTEND_PORT` (and `PROMETHEUS_PORT` or `GRAFANA_PORT` with `monitoring`) in `.env` if the defaults are taken; a backend run from the IDE then needs `DB_URL` and `KEYCLOAK_ISSUER_URI` pointed at them.

In the `app` profile the backend reaches the other services through the Compose network. Keycloak sets `KC_HOSTNAME` to `http://localhost:8180`, so tokens carry the same issuer whether the browser or the backend container asked for them. `STRIPE_SECRET_KEY` may stay empty: the backend container then starts with a placeholder test mode key, and only pass purchases fail.

The backend subscribes to vehicle telemetry from the Mosquitto broker in this stack (ADR 0006). A backend run from the IDE uses the default `MQTT_URL`, `tcp://localhost:1883`; in the `app` profile Compose sets it to `tcp://mosquitto:1883`. `MQTT_USERNAME` and `MQTT_PASSWORD` are for a broker that requires them, and `MQTT_ENABLED=false` turns the adapter off. Without a reachable broker the backend still starts and retries every 5 seconds. The session is kept per `MQTT_CLIENT_ID` (default `riaride-backend`), so run one backend per client id.

## Demo data

Set `SPRING_PROFILES_ACTIVE=demo` in `.env` before starting the `app` profile, then run `infra/keycloak/create-dev-users.sh`. The backend applies [`db/demo/R__demo_data.sql`](../backend/src/main/resources/db/demo/R__demo_data.sql) after the migrations (RIA-124), on an empty database: start from `docker compose -f infra/compose.yaml --profile app down -v` if the stack already has data. Everything is synthetic:

- 8 hubs: the three Marés hotels and five tourist spots. Mercado do Peixe is full and Salinas de Vila Ria almost empty.
- 45 e-bikes (`EB-101` to `EB-145`): available ones at every battery level, some below 20 %, four in maintenance (three with an open ticket, one deactivated by the operator) and two retired. The hub ids and codes match the simulator's [`fleet.json`](../simulator/src/riaride_simulator/fleet.json), so with the `sim` profile the bikes report telemetry.
- Maintenance tickets: three open (one past its deadline and assigned to nobody), six closed over the last week, and 18 closed last month, six per hotel, one in six after its deadline.
- Stays: `DMGUEST5` (Marés Praia) belongs to `guest.demo`; `DMCENTR2`, `DMPRAYA3` and `DMSALNS4` are free for signing up a new guest during a demo. These four start with about two weeks and are extended (below); `DMCENTR6` has ended.
- `guest.demo` has an active stay pass, bought and first used yesterday, with its deposit held, and two trips yesterday: one short, one 20 minutes past the 3 hours, whose overtime (4.00 EUR) was charged.
- Last month: 45 guests who have checked out (15 per hotel, stay codes starting with `DH`, no Keycloak account), each with a pass (1-day, 3-day or stay) and three trips, 30 a month starting at each hotel's hub, so the KPI page has a full month. Two in ten trips went past the 3 hours and their overtime was charged, except one whose card was declined. Every deposit was refunded, less that unpaid overtime for one guest, except one the provider refused, left for manual follow-up (`REFUND_FAILED`).
- Three suggested routes, one per hotel.

The seed cannot know Keycloak's ids, so `guest.demo` and `technician.rodaleve` appear as placeholders until `create-dev-users.sh` links them. Signing up a new guest also needs the `riaride-backend` client secret in `.env` (see *Keycloak* below). The payment references in the seed are made up: the passes and refunds shown are history, never sent to Stripe.

Dates are relative to when each row is added. Flyway applies the seed again only when the file changes, so with the `demo` profile the backend also applies it on every start and once a day, at 00:05 in Vila Ria ([`DemoDataRefresher`](../backend/src/main/java/com/riaride/DemoDataRefresher.java), RIA-1144). Applying it again duplicates nothing and:

- extends the four demo stays, and `guest.demo`'s pass with its stay, when a week or less is left, so the pass never expires and the free codes keep working;
- adds the month that has just ended (45 guests, their passes, trips and charges, and 18 closed tickets), so the KPI page, which shows last month, is never empty.

What does age: `guest.demo`'s two trips and the tickets of the last week keep their dates, and the three open tickets are past their deadline after a day. A free stay code is used up once a guest signs up with it; a hotel manager can register another stay. `down -v` loads everything again for today.

The demo data is never applied without the `demo` profile, so the backend's tests do not see it; `DemoDataIT` checks it on a database of its own. Once a database has the demo data, the backend no longer starts without the `demo` profile: Flyway finds an applied migration it cannot resolve and stops, so turning the profile off needs `down -v`. The same goes for a stack loaded before RIA-1144, whose last month would be added twice. Everything in the data is synthetic, so its free stay codes are public on purpose, and a stack with real guests must never set the profile.

Staging and production load the same data, with their own users ([`deploy/README.md`](deploy/README.md#demo-data-and-users)).

## Monitoring

```sh
docker compose -f infra/compose.yaml --profile monitoring up -d
```

Grafana opens at `http://localhost:3000` (set `GRAFANA_PORT` if taken) and loads the dashboard *RiaRide technical metrics* (uid `riaride-technical-metrics`) from [`monitoring/grafana/`](monitoring/grafana/); anyone can view it, and `admin` with `GRAFANA_ADMIN_PASSWORD` can explore. It refreshes every 5 s over the last 15 minutes. Three panels are the technical metrics of the hotel backoffice page: API latency (p95, in ms), error rate (server errors as a percentage of requests) and telemetry lag (latest reading, in s; after more than 30 s with no reading, the age of the latest reading, so it grows while telemetry is stopped, RIA-1136). They read the backend's `riaride_api_latency_seconds`, `riaride_api_server_errors_total`, `riaride_api_requests_total` and `riaride_telemetry_lag_seconds`, so the dashboard and the page show the same numbers. The lag panel also shows the p95 over 5 minutes of every reading's lag (`riaride_telemetry_reading_lag_seconds`, the SLO3 alert's), and a fourth panel the active trips and bookings (`riaride_trips_active`, `riaride_reservations_active`, counted every 15 s) (RIA-143).

Prometheus (`http://localhost:9090`, `PROMETHEUS_PORT`) scrapes `/actuator/prometheus` on the backend's management port every 15 s from two targets, [`monitoring/prometheus.yml`](monitoring/prometheus.yml): `backend:9081`, the `app` profile's container, and `host.docker.internal:9081`, a backend run from the IDE. The one not running shows as down. Reaching the host works because `./mvnw spring-boot:run` binds `0.0.0.0`, which also makes the management port reachable from the local network while it runs. A host firewall (ufw, for example) may block the Docker host gateway: allow the Compose network to reach port 9081 if the target stays down. Staging also runs the profile ([`deploy/README.md`](deploy/README.md#monitoring)); production does not yet.

### Deployment dashboard and logs (RIA-175)

The *RiaRide deployment* dashboard ([`monitoring/grafana/dashboards/riaride-deployment.json`](monitoring/grafana/dashboards/riaride-deployment.json), QA Manual 4.3) shows the status of the backend and of each component it needs, memory, CPU, the database pool, requests per second, p95 latency, error rate and the backend's logs. The logs come from Loki ([ADR 0015](../docs/architecture/adr/0015-loki-logs.md)), which Alloy fills from Docker ([`monitoring/alloy.alloy`](monitoring/alloy.alloy), read-only socket), labelled with the Compose `service`; neither has a host port. Start it with the platform, so there are logs to show:

```sh
docker compose -f infra/compose.yaml --profile app --profile sim --profile monitoring up -d --build
```

- **Backend metrics:** Actuator answers on the management port (`MANAGEMENT_PORT`, default 9081), which Compose does not publish. From the host: `docker compose -f infra/compose.yaml exec backend curl -s localhost:9081/actuator/prometheus`, or `/actuator/health` there for every component's details. A backend run from the IDE opens 9081 on the host; set `MANAGEMENT_PORT` if that port is taken.
- **Logs:** the backend container logs JSON (`LOGGING_STRUCTURED_FORMAT_CONSOLE=ecs`); from the IDE and in the tests it logs plain text, with the trace id on each line. Every problem detail has a `traceId`: paste it in the dashboard's "Trace id" box to see that request's log lines, or search in Explore with `{service="backend"} | traceId="<id>"`.
- **Dashboard changes:** the dashboard is read from [`monitoring/grafana/dashboards/riaride-deployment.json`](monitoring/grafana/dashboards/riaride-deployment.json) and cannot be saved from the UI. Edit a copy in Grafana, export its JSON (Share, Export, without "Export for sharing externally") over that file, and commit it.
- **Failure scenario:** stop the database (`docker compose -f infra/compose.yaml stop postgres`): within a minute the database and backend tiles turn DOWN, API calls answer 503 and show on the error panels, and their `traceId` finds the exception in the logs. Recorded in [`docs/reports/qa-manual/evidence/ria-175-database-down.md`](../docs/reports/qa-manual/evidence/ria-175-database-down.md), with the memory each monitoring container uses.
- **Deployed:** one monitoring stack watches staging and production, with Grafana at the staging `<PUBLIC_URL>/grafana/` and an `environment` variable on the dashboards ([`deploy/README.md`](deploy/README.md#monitoring)). Locally the series carry `environment=local`.

### SLO alerts (RIA-143)

Grafana evaluates an alert rule on each SLO every minute ([`monitoring/grafana/provisioning/alerting/slo-rules.yaml`](monitoring/grafana/provisioning/alerting/slo-rules.yaml), QA Manual 4.3) and emails the firing and resolved alerts to `ALERT_EMAIL_TO` through the SMTP server in `SMTP_HOST` ([`notifications.yaml`](monitoring/grafana/provisioning/alerting/notifications.yaml)). Without `SMTP_HOST` the local stack sends no email, and the alerts show in Grafana under *Alerting → Alert rules*, in the folder *RiaRide SLOs*. The rules cannot be edited in the UI: change the file and restart Grafana. Without the simulator (the `sim` profile), no telemetry arrives, so *SLO3: no telemetry reading for 2 minutes* fires about 3 minutes after the backend starts and stays firing: that is expected.

- **Tests:** `infra/monitoring/alerting-tests/run.sh` runs promtool's unit tests of the rules ([`slo-rules.test.yml`](monitoring/alerting-tests/slo-rules.test.yml)), and `infra/monitoring/alerting-tests/check-grafana-provisioning.sh` starts Grafana on ports 13000 and 19090, as its own Compose project, and checks that it loaded the five rules with their queries, the contact point with its addresses and the policy, and that its log shows none of the email settings. Both need Docker and jq, the second also curl, and both run in the *Infra lint* workflow.
- **See an email locally:** run a mail catcher on the stack's network, `docker run -d --rm --name mailpit --network riaride_default -p 127.0.0.1:8025:8025 axllent/mailpit`, set `SMTP_HOST=mailpit:1025`, `SMTP_FROM=alerts@riaride.test` and `ALERT_EMAIL_TO=team@riaride.test` in `infra/.env`, and recreate Grafana (`docker compose -f infra/compose.yaml --profile monitoring up -d grafana`). Stop the simulator (`docker compose -f infra/compose.yaml stop simulator`): within 3 to 4 minutes the rule *SLO3: no telemetry reading for 2 minutes* fires and its email shows at `http://localhost:8025`; start the simulator again and the resolved email follows within 5 minutes (the policy's group interval). A recorded run: [`docs/reports/qa-manual/evidence/ria-143-alert-local.md`](../docs/reports/qa-manual/evidence/ria-143-alert-local.md).

## Deployment

Staging and production run on the university VM with the same Compose file plus [`compose.deploy.yaml`](compose.deploy.yaml): GHCR images, HTTPS through an edge proxy, and Keycloak under `/auth`. Pipeline, VM setup and operations: [`deploy/README.md`](deploy/README.md).

## Keycloak

- `keycloak/riaride-realm.json` is the realm: roles `GUEST`, `OPERATOR`, `TECHNICIAN`, `HOTEL_MANAGER`, `ADMIN`; the public client `riaride-spa` (Authorization Code with PKCE), which may redirect back to `http://localhost:5173` (dev server) and `http://localhost:8081` (frontend container, so keep `FRONTEND_PORT` at 8081 to log in there); a user profile with the admin-only attribute `hotel_id`, which the token carries as the `hotel_id` claim. It contains no users and no secrets, except the service account of `riaride-backend` (below). Keycloak imports it on start only if the realm does not exist; to re-import, remove the volume (`docker compose -f infra/compose.yaml down -v`). A realm imported before a later change to this file keeps the old settings: for example, without the client's `post.logout.redirect.uris`, logging out ends on Keycloak's "Invalid redirect uri" page. Re-import, or set the value by hand (*Clients → riaride-spa → Settings → Valid post logout redirect URIs*).
- `keycloak/Dockerfile` builds the Keycloak image with the login theme the realm uses (`loginTheme` `riaride`): Keycloak's pages drawn by the web app's own components, packed by Keycloakify from `frontend/` (see [`frontend/README.md`](../frontend/README.md#keycloaks-login-pages)). Compose builds it on the first `up`; after changing the theme, run `docker compose -f infra/compose.yaml up -d --build keycloak`. A stack whose realm was imported before the theme existed keeps the default look until the realm is re-imported (`down -v`), or until the theme is set by hand: *Realm settings → Themes → Login theme → riaride*. The backend's Keycloak test container runs without the theme; Keycloak then falls back to its default pages, which those tests do not use.
- Deployment (RIA-98, RIA-99, RIA-100): the realm lets `riaride-spa` redirect, log out and call from `localhost` only (`redirectUris`, `webOrigins` and `post.logout.redirect.uris`), and the silent SSO check loads `/silent-check-sso.html` from the same origins. A staging or production address must be added to those three lists before users can log in there. The frontend image also bakes `VITE_KEYCLOAK_URL` in at build time, so each environment needs its own image built with the public Keycloak address, or the address must move to runtime configuration.
- `riaride-backend` is the backend's confidential service client for the Admin API (ADR 0010): guest sign-up (RIA-51) creates and, when the local insert fails, deletes Keycloak users, and the admin's account creation (RIA-1148) uses the same permissions. Keycloak 26.8.2 also checks that a token sent to the Admin API was issued for it, so the client needs the built-in `kc-admin-api` scope as a default scope (without it every call answers 401 and no guest can sign up, and the admin's account creation gets a 401 that surfaces as a 503): `backend-client-secret.sh` gives it to a local stack, and `infra/deploy/configure-realm.sh` on every deploy. Its service account has only the `realm-management` roles `manage-users`, `view-users` and `view-realm`; Keycloak needs `view-realm` to list a role's users and groups, for the list of technicians (RIA-93). A realm imported before that role was added answers 403 to that list (the backend gives 503): re-import it, or add the role by hand (*Clients → riaride-backend → Service account roles → Assign role → realm-management view-realm*). Keycloak generates its secret when it imports the realm; copy it from the admin console (*Clients → riaride-backend → Credentials*) into `KEYCLOAK_BACKEND_CLIENT_SECRET` in the environment the backend runs in. `KEYCLOAK_ADMIN_URL` sets the Keycloak address the backend calls (default `http://localhost:8180`). Every Admin API call gives up after `riaride.keycloak.admin.connect-timeout` (2 s) to connect and `riaride.keycloak.admin.read-timeout` (5 s) to answer, and the request then fails with a 503. The technician check and the list of technicians for ticket assignment (RIA-93) use the same client.
- The backend's acceptance and integration tests import the same file into one Keycloak test container per build and read the generated secret from it.
- `keycloak/create-dev-users.sh` (users shared with the deployment in [`keycloak/users-lib.sh`](keycloak/users-lib.sh)) creates one manager per Marés hotel, an operator, a technician, an admin, a guest and `newcomer.rodaleve` (no role), all with `DEV_USER_PASSWORD`, plus the client `riaride-dev-cli`, which allows the password grant for local testing. It refuses to run when Docker points at a remote daemon, and passes passwords through stdin or the environment (`KC_CLI_PASSWORD` for the admin login), never as command arguments.

Hotel ids are fixed by the backend's Flyway migration `V1__accounts_hotel_and_stay.sql`:

| Hotel | `hotel_id` |
|---|---|
| Marés Centro | `00000000-0000-0000-0000-000000000001` |
| Marés Praia | `00000000-0000-0000-0000-000000000002` |
| Marés Salinas | `00000000-0000-0000-0000-000000000003` |
