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

To be filled in after the session.

| Field | Value |
|---|---|
| Session notes | |
| Time spent on the charter / off it / on setup | |
| Bugs | |
| New automated tests | |
| Open questions | |
| Next charter | |
