# Charter: the bike's state from telemetry

## Charter

| Field | Value |
|---|---|
| Mission | Explore **the bike state the platform keeps from telemetry: battery, lock state, position and reported hub** using **the simulator, a raw MQTT client and the operator's fleet dashboard** to discover **bikes the platform shows or offers in a state the bike itself does not report** |
| Tester | Inês |
| Iteration | I5 |
| Timebox | 60 minutes |
| Jira task | [RIA-142](https://riaride.atlassian.net/browse/RIA-142) |
| Stories and business rules | RIA-58, RIA-61; BR10, BR12, BR13 |

**Why this area.** RIA-58 merged this iteration: the backend now stores the lock state, position and reported hub of each bike, not only its battery. It is an integration behind an adapter, with messages that can arrive late, twice or out of order, and the automated tests send them one at a time.

**Areas and risks to cover**

- A battery that falls below 20 % while the bike is booked, or during a trip, and whether it can still be booked or unlocked after the trip (BR12).
- A bike that reports a hub other than the one the platform has for it, or reports being unlocked with no trip, and what the fleet dashboard and the guest's hub list show.
- Repeated, stale and out-of-order telemetry, and a fault event that arrives after a later telemetry message (architecture, section on the telemetry adapter).
- An unlock the bike confirms after the 30 s timeout (BR13): the trip, the pass and the bike afterwards.
- A bike that stops sending telemetry: what the operator sees, and the telemetry lag in the technical metrics.

**Out of scope.** Tickets and the SLA (Maria's I4 session) and the guest UI's wording.

**Setup**

- Build: `dev` after #113 (RIA-58)
- Environment: local Compose stack, `docker compose -f infra/compose.yaml --profile app --profile sim up -d --build`
- Users and data: the demo data (`SPRING_PROFILES_ACTIVE=demo` in `infra/.env`); synthetic operator and guest from `infra/keycloak/create-dev-users.sh`; Stripe test mode
- Tools: `mosquitto_pub` and `mosquitto_sub` with messages that follow `contracts/mqtt/`, the simulator's logs, a database client to read the stored state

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

**Run by an agent.** This session was run by Claude (`ai:assisted`) on Inês's request. With the simulator stopped, the agent answered as the bikes with `mosquitto_pub` and `mosquitto_sub`, and checked the result through the API, the database and the operator's Fleet page (Playwright). Session date: 11 December 2026, with `dev` at `3c2dfaca` and the demo data.

| Field | Value |
|---|---|
| Session notes | [RIA-142, comment of 11 December](https://riaride.atlassian.net/browse/RIA-142?focusedCommentId=10211) |
| Time spent on the charter / off it / on setup | About 10 / 0 / 10 min |
| Bugs | [RIA-1134](https://riaride.atlassian.net/browse/RIA-1134) (High): a bike that reports itself unlocked with no trip stays available and bookable, and nothing locks it. [RIA-1135](https://riaride.atlassian.net/browse/RIA-1135): the hub a bike reports, its lock state and its last reading are stored but shown and used nowhere, so a bike is offered at a hub where it says it is not. [RIA-1136](https://riaride.atlassian.net/browse/RIA-1136): when telemetry stops, the lag shows 0.0 s and the fleet page says "Updated now". [RIA-1137](https://riaride.atlassian.net/browse/RIA-1137): `GET /reservations/current` with no booking mentions an id |
| New automated tests | To come with the fixes: an UNLOCKED reading newer than the end of the last trip (RIA-1134), and the lag with no reading (RIA-1136) |
| Open questions | For the Product Owner: should the start of a booked trip check the battery again (BR12)? Should a bike refused for low battery say so? |
| Next charter | The fleet's telemetry over a longer run on staging: the simulator restarted or the broker down while trips are in progress |

Everything else matched the rules: no booking below 20 % and none after a trip that ended below it (BR12); an unanswered unlock fails the trip and keeps the booking, and a late unlock is locked again (BR13); repeated, older, far-future and invalid readings are ignored or dropped with a warning; a fault older than the last reading still opens one ticket, once per fault id; and a fault on a reserved bike sends it to maintenance and cancels the booking.

## Debrief: second session

**Conducted by Inês with AI.** Inês chose the direction at each checkpoint, and Claude (`ai:assisted`) ran the steps and reported the results.
- Method: as in the first session, with the simulator stopped, we answered as the bikes with `mosquitto_pub` and `mosquitto_sub`. We restarted the simulator for the full flow at the end.
- Checks: the API, the database, Prometheus, and screenshots of the operator's Fleet page and the hotel backoffice (Playwright).
- Date and build: 13 December 2026, `dev` at `e8359027`, demo data.

| Field | Value |
|---|---|
| Session notes | [RIA-142, comment of 13 December](https://riaride.atlassian.net/browse/RIA-142?focusedCommentId=10228) |
| Time spent on the charter / off it / on setup | About 22 / 0 / 10 min (two idle gaps not counted) |
| Bugs | [RIA-1158](https://riaride.atlassian.net/browse/RIA-1158) (High): a reading stamped up to 1 minute ahead hides the correct readings after it, so a bike below 20 % stays bookable (BR12). [RIA-1159](https://riaride.atlassian.net/browse/RIA-1159): a reading stamped in the future keeps the telemetry lag at 0 s while telemetry is stopped |
| New automated tests | In review, not yet merged: a reading ahead of the server clock followed by a current one, in `VehicleTest` and `VehicleTelemetryTest` ([#279](https://github.com/TQS-RiaRide/RIARide/pull/279), RIA-1158), and the lag after a future reading with no later one, in `ServiceMetricsTest`, with a warning for a reading more than a minute ahead ([#280](https://github.com/TQS-RiaRide/RIARide/pull/280), RIA-1159). Also not yet tested: the adapter accepts a telemetry message with no `hubId`, which the schema requires |
| Open questions | For the Product Owner, in the session notes: <ul><li>the guest held to the same bike for 15 min after a failed unlock;</li><li>no alert for a bike unlocked away from any hub with no trip;</li><li>"Available" shown for bikes that cannot be booked;</li><li>a fleet-wide lag;</li><li>no low-battery bike in the demo while the simulator runs;</li><li>"E2E hub" hubs in the data</li></ul> |
| Next charter | The same as the first session's |

Checked again and matching the rules:
- The fixes for RIA-1134, RIA-1135 and RIA-1136 work.
- BR12 and BR13 work, including a stale UNLOCKED reading that does not confirm an unlock.
- Faults work, including a fault in the middle of a trip, which sends the bike to maintenance when the trip ends.
- The full flow with the simulator works: book, start, end at another hub.
