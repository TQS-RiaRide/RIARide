# Infrastructure

Docker Compose for the local development stack. By default it runs the infrastructure (PostgreSQL, Keycloak and Mosquitto), so the backend and frontend can run from the IDE. Two profiles add the rest of the platform in containers: `app` (backend and frontend) and `sim` (vehicle simulator). Monitoring joins when its story lands (architecture, section 4).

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
| Backend (`app`) | `http://localhost:8080` | Health at `/actuator/health` |
| Frontend (`app`) | `http://localhost:8081` | nginx; forwards `/api/v1` to the backend |
| Simulator (`sim`) | none | Publishes the demo fleet over MQTT to `mosquitto:1883` ([`simulator/README.md`](../simulator/README.md)) |

Ports bind to `127.0.0.1` only. Set `POSTGRES_PORT`, `KEYCLOAK_PORT`, `MQTT_PORT`, `BACKEND_PORT` or `FRONTEND_PORT` in `.env` if the defaults are taken; a backend run from the IDE then needs `DB_URL` and `KEYCLOAK_ISSUER_URI` pointed at them.

In the `app` profile the backend reaches the other services through the Compose network. Keycloak sets `KC_HOSTNAME` to `http://localhost:8180`, so tokens carry the same issuer whether the browser or the backend container asked for them. `STRIPE_SECRET_KEY` may stay empty: the backend container then starts with a placeholder test mode key, and only pass purchases fail.

The backend subscribes to vehicle telemetry from the Mosquitto broker in this stack (ADR 0006). A backend run from the IDE uses the default `MQTT_URL`, `tcp://localhost:1883`; in the `app` profile Compose sets it to `tcp://mosquitto:1883`. `MQTT_USERNAME` and `MQTT_PASSWORD` are for a broker that requires them, and `MQTT_ENABLED=false` turns the adapter off. Without a reachable broker the backend still starts and retries every 5 seconds. The session is kept per `MQTT_CLIENT_ID` (default `riaride-backend`), so run one backend per client id.

## Demo data

Set `SPRING_PROFILES_ACTIVE=demo` in `.env` before starting the `app` profile, then run `infra/keycloak/create-dev-users.sh`. The backend applies [`db/demo/R__demo_data.sql`](../backend/src/main/resources/db/demo/R__demo_data.sql) after the migrations (RIA-124), on an empty database: start from `docker compose -f infra/compose.yaml --profile app down -v` if the stack already has data. Everything is synthetic:

- 8 hubs: the three Marés hotels and five tourist spots. Mercado do Peixe is full and Salinas de Vila Ria almost empty.
- 45 e-bikes (`EB-101` to `EB-145`): available ones at every battery level, some below 20 %, four in maintenance (three with an open ticket, one deactivated by the operator) and two retired. The hub ids and codes match the simulator's [`fleet.json`](../simulator/src/riaride_simulator/fleet.json), so with the `sim` profile the bikes report telemetry.
- Maintenance tickets: three open (one past its deadline and assigned to nobody) and six closed over the last week.
- Stays: `DMGUEST5` (Marés Praia) belongs to `guest.demo`; `DMCENTR2`, `DMPRAYA3` and `DMSALNS4` are free for signing up a new guest during a demo; `DMCENTR6` has ended.
- Three suggested routes, one per hotel.

The seed cannot know Keycloak's ids, so `guest.demo` and `technician.rodaleve` appear as placeholders until `create-dev-users.sh` links them. Dates are relative to the day the data was loaded: after a few days the stays end, and `down -v` reloads them. The demo data is never applied without the `demo` profile, so the backend's tests and a production database do not see it; `DemoDataIT` checks it on a database of its own.

## Keycloak

- `keycloak/riaride-realm.json` is the realm: roles `GUEST`, `OPERATOR`, `TECHNICIAN`, `HOTEL_MANAGER`, `ADMIN`; the public client `riaride-spa` (Authorization Code with PKCE), which may redirect back to `http://localhost:5173` (dev server) and `http://localhost:8081` (frontend container, so keep `FRONTEND_PORT` at 8081 to log in there); a user profile with the admin-only attribute `hotel_id`, which the token carries as the `hotel_id` claim. It contains no users and no secrets, except the service account of `riaride-backend` (below). Keycloak imports it on start only if the realm does not exist; to re-import, remove the volume (`docker compose -f infra/compose.yaml down -v`). A realm imported before a later change to this file keeps the old settings: for example, without the client's `post.logout.redirect.uris`, logging out ends on Keycloak's "Invalid redirect uri" page. Re-import, or set the value by hand (*Clients → riaride-spa → Settings → Valid post logout redirect URIs*).
- `keycloak/Dockerfile` builds the Keycloak image with the login theme the realm uses (`loginTheme` `riaride`): Keycloak's pages drawn by the web app's own components, packed by Keycloakify from `frontend/` (see [`frontend/README.md`](../frontend/README.md#keycloaks-login-pages)). Compose builds it on the first `up`; after changing the theme, run `docker compose -f infra/compose.yaml up -d --build keycloak`. A stack whose realm was imported before the theme existed keeps the default look until the realm is re-imported (`down -v`), or until the theme is set by hand: *Realm settings → Themes → Login theme → riaride*. The backend's Keycloak test container runs without the theme; Keycloak then falls back to its default pages, which those tests do not use.
- Deployment (RIA-98, RIA-99, RIA-100): the realm lets `riaride-spa` redirect, log out and call from `localhost` only (`redirectUris`, `webOrigins` and `post.logout.redirect.uris`), and the silent SSO check loads `/silent-check-sso.html` from the same origins. A staging or production address must be added to those three lists before users can log in there. The frontend image also bakes `VITE_KEYCLOAK_URL` in at build time, so each environment needs its own image built with the public Keycloak address, or the address must move to runtime configuration.
- `riaride-backend` is the backend's confidential service client for the Admin API (ADR 0010): guest sign-up (RIA-51) creates and, when the local insert fails, deletes Keycloak users. Its service account has only the `realm-management` roles `manage-users`, `view-users` and `view-realm`; Keycloak needs `view-realm` to list a role's users and groups, for the list of technicians (RIA-93). A realm imported before that role was added answers 403 to that list (the backend gives 503): re-import it, or add the role by hand (*Clients → riaride-backend → Service account roles → Assign role → realm-management view-realm*). Keycloak generates its secret when it imports the realm; copy it from the admin console (*Clients → riaride-backend → Credentials*) into `KEYCLOAK_BACKEND_CLIENT_SECRET` in the environment the backend runs in. `KEYCLOAK_ADMIN_URL` sets the Keycloak address the backend calls (default `http://localhost:8180`). Every Admin API call gives up after `riaride.keycloak.admin.connect-timeout` (2 s) to connect and `riaride.keycloak.admin.read-timeout` (5 s) to answer, and the request then fails with a 503. The technician check and the list of technicians for ticket assignment (RIA-93) use the same client.
- The backend's acceptance and integration tests import the same file into one Keycloak test container per build and read the generated secret from it.
- `keycloak/create-dev-users.sh` creates one manager per Marés hotel, an operator, a technician, an admin and a guest, all with `DEV_USER_PASSWORD`, plus the client `riaride-dev-cli`, which allows the password grant for local testing. It refuses to run when Docker points at a remote daemon, and passes passwords through stdin or the environment (`KC_CLI_PASSWORD` for the admin login), never as command arguments.

Hotel ids are fixed by the backend's Flyway migration `V1__accounts_hotel_and_stay.sql`:

| Hotel | `hotel_id` |
|---|---|
| Marés Centro | `00000000-0000-0000-0000-000000000001` |
| Marés Praia | `00000000-0000-0000-0000-000000000002` |
| Marés Salinas | `00000000-0000-0000-0000-000000000003` |
