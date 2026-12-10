# Charter: the hotel backoffice, its rules and its KPIs

## Charter

| Field | Value |
|---|---|
| Mission | Explore **the hotel manager's backoffice** (service KPIs, rules of use and hub capacity) with **two hotel managers, the demo data and trips running on the simulator** to discover **wrong KPIs, rules applied to the wrong trips, and a manager reaching another hotel's data** |
| Tester | Inês |
| Iteration | I4 |
| Timebox | 60 minutes |
| Jira task | [RIA-142](https://riaride.atlassian.net/browse/RIA-142) |
| Stories and business rules | RIA-96, RIA-122, RIA-1099; BR7, BR10 |

**Why this area.** The backoffice is what the hotel group sees in the demo. The KPIs are computed from a month of trips and tickets, the rules of use change what a guest pays, and each manager must see only their own hotel. The unit tests use fixed data and one hotel at a time.

**Areas and risks to cover**

- A change to the maximum trip duration while a trip is in progress: it applies only to trips that start afterwards, and the overtime of the trip in progress does not move (BR7).
- The limits of the maximum trip duration (15 minutes and 24 hours) and the values just outside them, in the UI and through the API.
- A hub's capacity set below the bikes docked there now, and to zero: what the guest sees when ending a trip there (BR10).
- The manager of Marés Praia (`manager.praia`) trying to read or change Marés Centro's hubs and KPIs, in the UI and through the API with their own token.
- The rules of use are one set for the whole group (RIA-96): what the other managers see after one of them changes the maximum duration, and two managers saving at the same time.
- The KPIs (utilization, availability against the SLA, trips per day, time to repair) checked by hand against the demo data for one hotel and one month, including a month with no trips.
- The same screens in Portuguese, with numbers, percentages and dates in that language's format.

**Out of scope.** The technical metrics (RIA-123, not merged yet) and the operator's dashboard.

**Setup**

- Build: `dev` after [PR #149](https://github.com/TQS-RiaRide/RIARide/pull/149) (demo data); the rules of use and hub capacity panels from the branch of [PR #157](https://github.com/TQS-RiaRide/RIARide/pull/157) if it is not merged yet
- Environment: local Compose stack with `SPRING_PROFILES_ACTIVE=demo` in `infra/.env`, `docker compose -f infra/compose.yaml --profile app --profile sim up -d --build`
- Users and data: synthetic users from `infra/keycloak/create-dev-users.sh` (one manager per hotel); the demo seed's stays, passes and past trips
- Tools: browser, REST client, database client (to count trips and tickets for the KPIs), backend logs

## Session sheet

The same sheet is posted as a comment on the Jira task, which is where the team reads it.

```
Charter:
Tester / date / duration:
Build (commit) and environment:
What I covered:
Notes and observations:
Bugs opened: RIA-…
Test gaps (new tests): …
Questions for the Product Owner:
```

## Debrief

Filled in after the session, with another member or at the iteration review.

| Field | Value |
|---|---|
| Session notes | <link to the Jira comment> |
| Time spent on the charter / off it / on setup | <for example, 40 / 5 / 15 min> |
| Bugs | RIA-<n> (<one line>) |
| New automated tests | <test class or PR> |
| Open questions | <for the Product Owner, or "none"> |
| Next charter | <area worth exploring next iteration, or "none"> |
