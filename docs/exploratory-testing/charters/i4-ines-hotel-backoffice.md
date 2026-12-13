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

**Run by an agent.** This session was run by Claude (`ai:assisted`) on Inês's request, through the API with each role's token, the database to check the KPIs by hand, and Playwright for the backoffice screens in English and Portuguese. Session date: 11 December 2026, during I5, so the build is `dev` at `3c2dfaca` with the demo data; the rules of use and hub capacity panels were already merged.

| Field | Value |
|---|---|
| Session notes | [RIA-142, comment of 11 December](https://riaride.atlassian.net/browse/RIA-142?focusedCommentId=10210) |
| Time spent on the charter / off it / on setup | About 15 / 0 / 20 min |
| Bugs | [RIA-1130](https://riaride.atlassian.net/browse/RIA-1130) (High): a closed month's KPIs change when a bike moves to another hotel's hub today, since fleet time and tickets go to the hotel where the bike is now. [RIA-1131](https://riaride.atlassian.net/browse/RIA-1131): a month with no closed tickets shows 0.0 % availability against the SLA. [RIA-1132](https://riaride.atlassian.net/browse/RIA-1132): the stay and route forms offer a hotel manager the other hotels, which the backend refuses with 403. [RIA-1133](https://riaride.atlassian.net/browse/RIA-1133): "cabe" for "cabem" in the Portuguese capacity panel |
| New automated tests | To come with the fixes: a closed month's KPIs unchanged after a bike moves (RIA-1130), and `KpiCalculator` with no closed tickets (RIA-1131) |
| Open questions | For the Product Owner: which hotel a bike's month counts for (RIA-1130); "—" or 100 % for a month with no closed tickets (RIA-1131); whether a hub's capacity has an upper limit (1 000 000 is accepted) |
| Since answered | After the session, the Product Owner answered all three: a bike's month counts for the hotel where it was at the time (RIA-1130, #217); a month with no closed tickets shows 100 % (RIA-1131, #213); and a hub holds 1 to 50 bikes, opened as bug [RIA-1154](https://riaride.atlassian.net/browse/RIA-1154) (#214). The rows above are kept as they were on the day |
| Next charter | The KPIs again once RIA-1130 is fixed, across a month boundary and with bikes moving between hotels |

Everything else matched the rules: the November KPIs checked by hand (utilization 0.8 %, 1.0 trips per day, 83.3 % availability, 11.3 h to repair); a change of the maximum duration left the trip in progress with its overtime at 3 h (BR7); the duration limits of 15 min and 24 h, with the values just outside refused; two managers saving at once got a 409 instead of a lost update; a capacity below the docked bikes refused with 409, and a full hub refusing the end of a trip with three nearby hubs (BR10); and every attempt by the Marés Praia manager on Marés Centro's hubs, KPIs, stays and routes refused or ignored.
