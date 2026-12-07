# 5. API for developers

The API is versioned under `/api/v1` and organized around resources (stays, guests, passes, hubs, vehicles, reservations, trips, tickets, routes, KPIs). Its OpenAPI document is served by the backend at `/v3/api-docs` (YAML at `/v3/api-docs.yaml`), and Swagger UI at `/swagger-ui.html` (locally, `http://localhost:8080/swagger-ui.html`); both are public, and calling an endpoint from Swagger UI needs a Keycloak access token (Authorize), except guest sign-up. `API_DOCS_ENABLED=false` turns both off. `OpenApiDocumentationIT` fails when an endpoint is missing from the document. Errors use RFC 9457 Problem Details, and a 400 names each invalid field in `invalid-params`.

Implemented so far, on `dev`:

| Method and path | Role | What it does | Story |
|---|---|---|---|
| `POST /api/v1/stays` | Hotel manager, admin | Registers a stay and returns its stay code | 1.1 (RIA-50) |
| `POST /api/v1/guests` | Public | Signs a guest up with an email, a password and a stay code | 1.2 (RIA-51) |
| `POST /api/v1/passes` | Guest | Buys a pass, charging its price and the deposit | 2.1 (RIA-52) |
| `GET /api/v1/hubs` | Any platform role | Lists every hub by name, with its hotel, capacity, docked bikes and free slots | RIA-107 |
| `POST /api/v1/hubs` | Operator, admin | Registers a hub with its capacity | 6.1 (RIA-56) |
| `POST /api/v1/hubs/{hubId}/vehicles` | Operator, admin | Registers a bike at a hub with a free slot | 6.2 (RIA-57) |
| `GET /api/v1/hubs/{hubId}/vehicles?type=` | Guest, operator, admin | Lists the vehicles at a hub, optionally of one type, each marked bookable | 3.1 and 9.2 (RIA-53, RIA-59) |
| `PUT /api/v1/hubs/{hubId}/capacity` | Hotel manager, admin | Sets how many bikes a hub takes; a hotel manager changes the hubs of their hotel and the tourist spots, and a capacity below the bikes docked is a 409 | 8.2 (RIA-96) |
| `GET /api/v1/pass-prices` | Anyone, no login | Lists the base price and deposit of each pass type, the same at every hotel (BR3), shortest pass first | 8.2 (RIA-121) |
| `PUT /api/v1/pass-prices/{passType}` | Hotel manager, admin | Changes the price of a pass type (0.01 EUR to 500.00 EUR) for new purchases at every hotel; passes already bought keep theirs, and the deposit is not changed. 404 for an unknown pass type | 8.2 (RIA-121) |
| `POST /api/v1/routes` | Hotel manager, admin | Publishes a suggested route: a name (up to 80 characters) and 3 to 12 hub ids in order, starting at a hotel's hub and ending at the same hotel, never the same hub twice in a row. A hotel manager publishes from their own hotel only (403 otherwise). 201 with `Location` | 4.1 (RIA-115) |
| `GET /api/v1/routes` | Guest, hotel manager, admin | Lists the suggested routes, each with its hubs in order and the bikes a guest can book at the first hub now (available, battery ≥ 20 %); for a guest, the routes from the hotel of their stay come first, then by name | 4.2 (RIA-116) |
| `GET /api/v1/routes/{id}` | Guest, hotel manager, admin | Opens one route, as listed above. 400 for an id that is not a UUID, 404 for an unknown route | 4.2 (RIA-116) |
| `GET /api/v1/usage-rules` | Hotel manager, admin | Reads the rules of use in force: the maximum trip duration and when it took effect | 8.2 (RIA-96) |
| `PUT /api/v1/usage-rules` | Hotel manager, admin | Changes the maximum trip duration (15 min to 24 h), for trips that start from then on | 8.2 (RIA-96) |
| `PUT /api/v1/vehicles/{id}/status` | Operator, admin | Activates (`AVAILABLE`), deactivates (`MAINTENANCE`) or retires (`RETIRED`) a bike; a retired bike leaves its hub, and a change the lifecycle does not allow, such as retiring a bike in use, is a 409 | 6.3 (RIA-91) |
| `GET /api/v1/passes/current` | Guest | Reads the guest's open pass, with its activation, expiry and the end of the stay; 404 when the guest holds none | RIA-107 |
| `POST /api/v1/tickets` | Operator, admin | Opens a maintenance ticket for a bike, given its code and the fault, due 24 hours later. An available or reserved bike moves to maintenance (its reservation is cancelled); a bike in use stays in use, flagged `maintenancePending`, and moves to maintenance when its trip ends. Unknown bike 404, retired bike 409 | 7.1 (RIA-92) |
| `PUT /api/v1/tickets/{id}/technician` | Operator, admin | Assigns an open ticket to a technician, given their Keycloak user id (`technicianId`, a lowercase UUID), or reassigns it to another one; the ticket stays `OPEN`. Answers the ticket as `POST /api/v1/tickets` does, plus `technicianId`, `assignedAt` and `resolvedAt` (null while the ticket is open). Assigning the technician the ticket already has changes nothing and keeps `assignedAt`. The technician is checked in Keycloak at that moment: an enabled user with the `TECHNICIAN` realm role, given directly, through a group or a composite role. Checked in this order: malformed body, `technicianId` or ticket id 400, unknown ticket 404, not a technician (no such user, disabled, or without the role) 422 naming `technicianId`, Keycloak unavailable 503, ticket no longer open 409 | 7.2 (RIA-93) |
| `GET /api/v1/tickets/assigned-to-me` | Technician | Lists the caller's own open tickets, earliest SLA deadline first, then by ticket id; each with its bike's code and state, its status, description, opening time, deadline and assignment | 7.2 (RIA-93) |
| `POST /api/v1/tickets/{id}/close` | Technician | The technician the ticket is assigned to closes it after the repair, with no body; the ticket becomes `CLOSED` with `resolvedAt`, the time to repair's end. Its bike returns to service: a bike in maintenance becomes `AVAILABLE`, a bike still on its trip is no longer flagged `maintenancePending`, and a bike that another open ticket keeps out of service, or that an operator deactivated, stays in maintenance until the operator activates it. Answers the ticket as `PUT /api/v1/tickets/{id}/technician` does, with the bike's state after the close. Checked in this order: malformed ticket id 400, unknown ticket 404, caller not the ticket's technician (a ticket assigned to nobody included) 403, ticket already closed 409, which keeps the first `resolvedAt` | 7.3 (RIA-94) |
| `GET /api/v1/technicians` | Operator, admin | Lists the technicians a ticket can be given to: the enabled Keycloak users with the `TECHNICIAN` role, given directly or through a group, each with their user id and name, ordered by name. 503 when Keycloak cannot answer | 7.2 (RIA-93) |
| `POST /api/v1/trips` | Guest | Starts a trip on a bike now; the trip starts when telemetry confirms the unlock | 3.2 (RIA-54) |
| `GET /api/v1/trips` | Guest | Lists the guest's own trips, active and past, newest first (at most 100). Each trip in use or ended has `overtimeStartsAt`, the earliest of the maximum duration, the pass expiry and the end of the stay (RIA-88, RIA-89); an ended trip has `overtime` with its blocks, amount and status: `NONE`, `PENDING` (being charged or retried), `CHARGED` or `UNPAID`. The same fields are in every trip answer | RIA-107, RIA-88 |
| `GET /api/v1/trips/{id}` | Guest | Reads one of the guest's own trips | 3.2 (RIA-54) |
| `POST /api/v1/trips/{id}/end` | Guest | Ends the guest's trip at a hub with a free slot | 3.4 (RIA-55) |
| `GET /api/v1/kpis` | Hotel manager, admin | Shows the service KPIs of a month per hotel, as the Product Owner defined them (RIA-127): the trips that started at the hotel's hubs (`trips`), utilization (trip time over the time its bikes were in the fleet), availability against the SLA (share of the tickets closed in the month within their 24-hour deadline), trips per day and average time to repair, each to one decimal. `month` (`YYYY-MM`) defaults to last month in Lisbon time; a month not over yet, or not written as `YYYY-MM`, answers 400 naming `month`. A hotel manager sees their own hotel; a manager whose token has no valid `hotel_id` sees none; an admin sees every hotel, by name. An empty month gives zeros | 8.3 (RIA-122) |
| `GET /api/v1/me` | Any logged-in user | Returns the user, their roles and the workspaces of the web app their roles may open | 1.3 (RIA-86) |
| `GET /api/v1/admin/accounts?search=&first=&max=` | Admin | Lists the Keycloak accounts whose username, name or email contains `search` (all when blank), in pages of `max` (1 to 100, default 50) from `first`; each with its id, username, name, email, whether it is active, and its direct platform roles. A page out of bounds is 400, Keycloak unavailable 503 | RIA-113 |
| `PUT /api/v1/admin/accounts/{id}/roles` | Admin | Sets the staff roles (`OPERATOR`, `TECHNICIAN`, `ADMIN`) the account has, given as `roles`; `GUEST` and `HOTEL_MANAGER` are kept as they are and cannot be given here (400). The change counts at the user's next login. An admin removing their own `ADMIN` role is a 409; unknown account 404, Keycloak unavailable 503 | RIA-113 |
| `PUT /api/v1/admin/accounts/{id}/status` | Admin | Deactivates (`active: false`) or reactivates an account: a deactivated account is disabled in Keycloak and its sessions are ended, so it can no longer log in; an access token it already holds is accepted until it expires (at most 5 minutes, the realm's token lifespan), as is the role set it was issued with. An admin deactivating their own account is a 409; unknown account 404, Keycloak unavailable 503 | RIA-113 |

Every endpoint except guest sign-up needs an access token from Keycloak. A request without a valid token gets 401, and a role that may not call an endpoint gets 403, before the request body is read; both are problem details. `RoleAccessMatrixIT` checks every endpoint against every role with real Keycloak tokens, and fails when a new endpoint is not in its matrix.

Workspaces per role (`GET /api/v1/me`, RIA-86):

| Role | Workspaces, in menu order |
|---|---|
| Guest | `GUEST_DASHBOARD` |
| Operator | `OPERATOR_DASHBOARD`, `MAINTENANCE_TICKETS` |
| Technician | `MAINTENANCE_TICKETS` |
| Hotel manager | `HOTEL_BACKOFFICE` |
| Admin | `OPERATOR_DASHBOARD`, `MAINTENANCE_TICKETS`, `HOTEL_BACKOFFICE`, `ACCOUNT_ADMINISTRATION` |
