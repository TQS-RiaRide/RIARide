# Charter: roles and the bike lifecycle

## Charter

| Field | Value |
|---|---|
| Mission | Explore **roles and the bike lifecycle** with **every role's token, an expired token and the REST API** to discover **data shown to the wrong role and bikes in an impossible state** |
| Tester | Tomás |
| Iteration | I3 |
| Timebox | 60 minutes |
| Jira task | [RIA-142](https://riaride.atlassian.net/browse/RIA-142) |
| Stories and business rules | RIA-86, RIA-91, RIA-92 |

**Why this area.** Access rules are spread over many endpoints, and a hotel manager may only see their own hotel (`hotel_id` claim). The lifecycle (`available`, `reserved`, `in use`, `maintenance`, `retired`) can be changed by operators while guests use the same bike.

**Areas and risks to cover**

- Every endpoint with each role's token (guest, operator, technician, hotel manager, admin), with no token and with an expired one: 401 and 403 where expected, never data.
- A hotel manager reading or changing another hotel's stays, hubs or KPIs.
- A guest reading another guest's pass, trips or charges by changing an id.
- Retiring, deactivating or sending to maintenance a bike that is reserved or in use.
- Opening a maintenance ticket for a bike in use, and assigning it to a non-technician.
- Error bodies: RFC 9457 problem details, with no stack traces or internal ids.

**Out of scope.** The web UI; load.

**Setup**

- Build: `dev`
- Environment: local Compose stack, `docker compose -f infra/compose.yaml --profile app --profile sim up -d --build`
- Users and data: tokens for the synthetic users from `infra/keycloak/create-dev-users.sh` (`riaride-dev-cli` client); hubs and bikes registered as `operator.rodaleve`
- Tools: REST client, JWT decoder, backend logs

## Debrief

**Run by an agent.** This session was run by Claude (`ai:assisted`) on Tomás's charter, on 14 December 2026, through the REST API with a driver script and one token per synthetic role (`riaride-dev-cli`). It is not the member's own 60-minute session, which is still to do: a person finds what an agent does not look for. Build: `dev` at `df7c280b` with the fix of [PR #254](https://github.com/TQS-RiaRide/RIARide/pull/254) applied locally (`e57565ba`), since Keycloak 26.8.2 refuses guest sign-up without it; local Compose stack with `--profile app --profile sim` and `SPRING_PROFILES_ACTIVE=demo`. Nothing was posted to Jira: the findings below are for the team to open as bugs.

| Field | Value |
|---|---|
| Session notes | Below, under *Session notes* (not yet posted to the [RIA-142](https://riaride.atlassian.net/browse/RIA-142) task) |
| Time spent on the charter / off it / on setup | About 25 minutes on the charter. About 20 minutes on setup: the Postgres volume of an older stack had other passwords, so the stack ran under its own Compose project name; the backend client secret and the Keycloak scope were set by the scripts |
| Bugs | None. Every access rule tried held; two low-severity observations and three questions below |
| New automated tests | None. The role rules are already covered by the security tests; the observations below do not need a new test unless the team changes the behaviour |
| Open questions | Three, for the Product Owner, below |
| Next charter | The same matrix against staging with its real hotel ids; concurrent lifecycle changes while a guest books the same bike |

### Results

| # | Risk in the charter | What was tried | What happened |
|---|---|---|---|
| 1 | Every endpoint with each role | 19 read endpoints with no token, a garbage token and each of the 7 synthetic identities | 401 with no or a bad token, 403 for the wrong role, never data. Guest-only, operator-only, technician-only and admin-only endpoints answered 200 only for their role (hotel managers read `/stays`, `/kpis`, `/usage-rules`, `/routes`) |
| 2 | Writes with each role | 14 write endpoints with the same identities and dummy bodies | 403 before validation for every wrong role; the right role reached validation (400 or 404 for the dummy body) |
| 3 | Hotel manager and another hotel | `GET /stays` and `/kpis` by two managers; `POST /stays` for the other hotel; `PUT /hubs/{id}/capacity` on the other hotel's hub | Each manager sees only the own hotel's stays and KPIs; the other hotel's stay is refused with 403 *You can only register stays at the hotel you manage*; the other hotel's hub capacity is refused with 403 |
| 4 | A guest reading another guest's data | A second guest asked for the first guest's trip by id, and for ending it | 404 *You have no trip with this id*, the same answer as for an id that does not exist, so no sign that the trip exists. A hotel manager and an admin get 403 on `/trips/{id}` |
| 5 | Retire, deactivate or maintain a reserved or in-use bike | Operator sets `MAINTENANCE`, `RETIRED` and `AVAILABLE` on a reserved bike and on a bike in use | 409 *A bike that is reserved/in use cannot be changed to …* each time; the guest's reservation and trip were untouched. The statuses `IN_USE` and `RESERVED` cannot be set by hand (400) |
| 6 | A retired bike | Any change on a retired bike | 409 for every status: retired is final |
| 7 | Ticket on a bike in use, ticket assigned to a non-technician | `POST /tickets` for a bike in use; assign to a guest id, an unknown id and an admin account | The ticket is accepted (201) and the bike goes to `MAINTENANCE` when the trip ends; the three wrong assignees get 422 *The ticket can only be assigned to a technician*; a guest closing the ticket gets 403 |
| 8 | Expired token and problem details | A token with `exp` an hour in the past, and an `alg: none` token | 401 problem details with no stack trace and no internal id (only a trace id) |
| 9 | Guest sign-up | Second guest signed up with a stay code; the same code used again | 201, then 422 *The stay code is not valid* |
| 10 | Stay dates | Check-out before or equal to check-in; a stay already ended; a stay of 400 days; a 5,000-character name | 422 for the first three kinds of error, 400 for the name; the 400-day stay was accepted |

### Session notes

- Observation (low): a request with a malformed bearer token to a public endpoint (`/pass-prices`, `/gbfs/*`) answers 401, although the endpoint needs no token. Standard Spring resource-server behaviour, but a guest's expired token in a browser tab would also break the public price list.
- Observation (low): a path id that is not a UUID answers 400 with the framework's text, *Failed to convert 'id' with value: 'not-a-uuid'*, which repeats the parameter name and the value.
- Observation: the same bike can have several open tickets (two for `EB-101` from the probes). It may be intended, since two faults can be reported separately.
- Observation: `POST /hubs` by an operator was accepted, so a probe hub with no bikes ("Probe") appears as an empty tab in the guest's bike list. Not a defect, but the guest list shows every hub, empty or not.
- Question for the Product Owner: any hotel manager can set the base pass prices and the maximum trip duration for the whole group (`PUT /pass-prices/*` and `PUT /usage-rules` answered 200 for both managers). The story RIA-121 says so, and BR3 gives one price for all hotels; is it right that one hotel's manager changes it for the others, or should the admin own it?
- Question for the Product Owner: should a stay have a maximum length? A stay of 400 days was accepted. BR2 limits the pass to the check-out day, so a long stay only makes a long stay pass.
- Question for the Product Owner: `RETIRED` is final, and one `PUT` retires an available bike. Should retiring ask for confirmation or be undoable by an admin for a time?
- Not covered: a real expired token (the tampered one was used), concurrent lifecycle changes, `PUT /admin/accounts/{id}/roles` with real accounts (that is the I5 Tomás charter).
