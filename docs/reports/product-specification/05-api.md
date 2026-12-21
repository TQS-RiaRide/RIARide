# 5. API for developers

This chapter is for developers who want to call the RiaRide API. All endpoints are under /api/v1 and are organized around resources: stays, guests, passes, hubs, vehicles, reservations, trips, tickets, routes and KPIs.
The API is versioned under `/api/v1` and organized around resources (stays, guests, passes, hubs, vehicles, reservations, trips, tickets, routes, KPIs). Its OpenAPI document is served by the backend at `/api/v1/docs` (YAML at `/api/v1/docs.yaml`), and Swagger UI at `/api/v1/swagger-ui.html` (locally, `http://localhost:8080/api/v1/swagger-ui.html`); both are public, and calling an endpoint from Swagger UI needs a Keycloak access token (Authorize), except guest sign-up. `API_DOCS_ENABLED=false` turns both off. `OpenApiDocumentationIT` fails when an endpoint is missing from the document. Errors use RFC 9457 Problem Details, and a 400 names each invalid field in `invalid-params`. Before the check-in day of the guest's stay, sign-up, pass purchase, booking and trip start answer 422 `Stay not started`, with the date in `checkIn` (BR1).

The full OpenAPI document is served at /api/v1/docs (YAML at /api/v1/docs.yaml) and Swagger UI at /api/v1/swagger-ui.html. Both are public. The document describes the behaviour, fields and error answers of each endpoint; this chapter only lists the endpoints.

Every endpoint needs a Keycloak access token, except guest sign-up, the pass prices and the GBFS feed. Without a valid token the answer is 401, and a role that may not call the endpoint gets 403.

Errors are returned as RFC 9457 problem details, and a 400 lists each invalid field. Before the check-in day of the guest’s stay, sign-up, pass purchase, booking and trip start are refused with 422 (BR1).

The table lists each endpoint, the roles that may call it and the story it comes from.

| Method and path | Role | What it does | Story |
|---|---|---|---|
| `POST /api/v1/stays` | Hotel manager, admin | Registers a stay and returns its stay code | 1.1 (RIA-50) |
| `GET /api/v1/stays` | Hotel manager, admin | Lists the stays that have not ended, with their codes | 1.1 (RIA-1106) |
| `POST /api/v1/stays/{id}/check-out` | Hotel manager, admin | Checks a guest out early; the stay pass ends that day | 1.7 (RIA-1147) |
| `POST /api/v1/stays/{id}/cancel` | Hotel manager, admin | Cancels a stay that has not started | 1.7 (RIA-1147) |
| `POST /api/v1/guests` | Public | Signs a guest up with an email, a password and a stay code | 1.2 (RIA-51) |
| `GET /api/v1/guests/me/stay` | Guest | Reads the stay the guest's account is linked to | 1.5 (RIA-1142) |
| `POST /api/v1/guests/me/stays` | Guest | Links a returning guest to the stay of a new visit | 1.5 (RIA-1142) |
| `POST /api/v1/passes` | Guest | Buys a pass and charges its price and deposit | 2.1 (RIA-52) |
| `GET /api/v1/hubs` | Any platform role | Lists the hubs with capacity, docked bikes and free slots | 6.1 (RIA-56) |
| `POST /api/v1/hubs` | Operator, admin | Registers a hub with its capacity | 6.1 (RIA-56) |
| `PUT /api/v1/hubs/{hubId}` | Operator, admin | Renames and moves a hub | 6.5 (RIA-1149) |
| `DELETE /api/v1/hubs/{hubId}` | Operator, admin | Removes a hub that has no bikes and is on no route | 6.5 (RIA-1149) |
| `POST /api/v1/hubs/{hubId}/vehicles` | Operator, admin | Registers a bike at a hub with a free slot | 6.2 (RIA-57) |
| `GET /api/v1/hubs/{hubId}/vehicles?type=` | Guest, operator, admin | Lists the vehicles at a hub, optionally of one type | 3.1 (RIA-53) |
| `GET /api/v1/vehicles` | Operator, admin | Lists every registered bike with its state and battery | 6.4 (RIA-120) |
| `PUT /api/v1/hubs/{hubId}/capacity` | Hotel manager, admin | Sets a hub's capacity | 8.2 (RIA-96) |
| `GET /api/v1/pass-prices` | Anyone, no login | Lists the base price and deposit of each pass type | 8.1 (RIA-121) |
| `PUT /api/v1/pass-prices/{passType}` | Hotel manager, admin | Changes the price of a pass type for new purchases | 8.1 (RIA-121) |
| `POST /api/v1/routes` | Hotel manager, admin | Publishes a suggested route that starts and ends at a hotel | 4.1 (RIA-115) |
| `GET /api/v1/routes` | Guest, hotel manager, admin | Lists the suggested routes with the bikes available at the first hub | 4.2 (RIA-116) |
| `GET /api/v1/routes/{id}` | Guest, hotel manager, admin | Opens one suggested route | 4.2 (RIA-116) |
| `PUT /api/v1/routes/{id}` | Hotel manager, admin | Replaces a route's name and stops | 6.5 (RIA-1149) |
| `DELETE /api/v1/routes/{id}` | Hotel manager, admin | Deletes a route | 6.5 (RIA-1149) |
| `GET /api/v1/usage-rules` | Hotel manager, admin | Reads the rules of use in force | 8.2 (RIA-96) |
| `PUT /api/v1/usage-rules` | Hotel manager, admin | Changes the maximum trip duration | 8.2 (RIA-96) |
| `PUT /api/v1/vehicles/{id}/status` | Operator, admin | Activates, deactivates or retires a bike | 6.3 (RIA-91) |
| `PUT /api/v1/vehicles/{id}/hub` | Operator, admin | Moves a docked bike to another hub | 6.6 (RIA-133) |
| `GET /api/v1/passes` | Guest | Lists the guest's passes, with the deposit state | 5.1 (RIA-1140) |
| `GET /api/v1/passes/current` | Guest | Reads the guest's open pass | 5.1 (RIA-107) |
| `POST /api/v1/tickets` | Operator, admin | Opens a maintenance ticket for a bike | 7.1 (RIA-92) |
| `PUT /api/v1/tickets/{id}/technician` | Operator, admin | Assigns an open ticket to a technician | 7.2 (RIA-93) |
| `GET /api/v1/tickets/assigned-to-me` | Technician | Lists the technician's own open tickets | 7.2 (RIA-93) |
| `POST /api/v1/tickets/{id}/close` | Technician | Closes a ticket after the repair, optionally attributing damage to the guest | 7.3 (RIA-94) |
| `POST /api/v1/tickets/{id}/battery-swap` | Technician | Records a battery swap and closes a battery ticket | 7.6 (RIA-3822) |
| `GET /api/v1/tickets` | Operator, admin | Lists the open tickets, with the ones outside the SLA flagged | 7.4 (RIA-95) |
| `GET /api/v1/fleet-dashboard` | Operator, admin | Shows hub occupancy and the open tickets | 6.4 (RIA-120) |
| `GET /api/v1/tickets/closed` | Operator, admin | Lists the closed tickets | 7.5 (RIA-1145) |
| `GET /api/v1/tickets/assigned-to-me/closed` | Technician | Lists the technician's own closed tickets | 7.5 (RIA-1145) |
| `GET /api/v1/technicians` | Operator, admin | Lists the technicians a ticket can be assigned to | 7.2 (RIA-93) |
| `POST /api/v1/reservations` | Guest | Books a bike in advance and holds it for 15 minutes | 3.3 (RIA-90) |
| `GET /api/v1/reservations/{id}` | Guest | Reads one of the guest's bookings | 3.3 (RIA-90) |
| `GET /api/v1/reservations/current` | Guest | Reads the guest's current booking | 3.3 (RIA-1098) |
| `POST /api/v1/trips` | Guest | Starts a trip on a bike now | 3.2 (RIA-54) |
| `GET /api/v1/trips` | Guest | Lists the guest's trips and their overtime | 5.2 (RIA-88) |
| `GET /api/v1/trips/{id}` | Guest | Reads one of the guest's trips | 3.2 (RIA-54) |
| `POST /api/v1/trips/{id}/end` | Guest | Ends the guest's trip at a hub with a free slot | 3.4 (RIA-55) |
| `POST /api/v1/trips/{id}/problem` | Guest | Reports a problem with the trip's bike and opens a ticket | 3.6 (RIA-3830) |
| `GET /api/v1/usage-rules/hotels` | Hotel manager, admin | Lists the vehicle types each hotel allows | 8.6 (RIA-3823) |
| `PUT /api/v1/usage-rules/hotels/{hotelId}` | Hotel manager, admin | Sets the vehicle types a hotel allows | 8.6 (RIA-3823) |
| `GET /api/v1/kpis` | Hotel manager, admin | Shows the four service KPIs of a month, per hotel | 8.3 (RIA-122) |
| `GET /api/v1/tech-metrics` | Hotel manager, admin | Shows API latency, error rate and telemetry lag | 8.4 (RIA-123) |
| `GET /api/v1/gbfs/gbfs.json and system_information.json, vehicle_types.json, station_information.json, station_status.json under the same path` | Anyone, no login | The network as a public GBFS v3.0 feed, with no personal data | 9.4 (RIA-1116) |
| `GET /api/v1/me` | Any logged-in user | Returns the user, their roles and the workspaces they can open | 1.3 (RIA-86) |
| `GET /api/v1/admin/accounts?search=&first=&max=` | Admin | Lists user accounts, in pages | 1.4 (RIA-113) |
| `POST /api/v1/admin/accounts` | Admin | Creates a staff account | 1.6 (RIA-1148) |
| `PUT /api/v1/admin/accounts/{id}/roles` | Admin | Sets an account's staff roles | 1.4 (RIA-113) |
| `PUT /api/v1/admin/accounts/{id}/status` | Admin | Deactivates or reactivates an account | 1.4 (RIA-113) |

After login, the frontend calls GET /api/v1/me (RIA-86) to know which workspaces to show. Each role gets these, in menu order:

| Role | Workspaces, in menu order |
|---|---|
| Guest | GUEST_DASHBOARD |
| Operator | OPERATOR_DASHBOARD, MAINTENANCE_TICKETS |
| Technician | MAINTENANCE_TICKETS |
| Hotel manager | HOTEL_BACKOFFICE |
| Admin | OPERATOR_DASHBOARD, MAINTENANCE_TICKETS, HOTEL_BACKOFFICE, ACCOUNT_ADMINISTRATION |
