# Charter: trips under contention

## Charter

| Field | Value |
|---|---|
| Mission | Explore **starting and ending trips under contention** with **two guests, the simulator and parallel requests** to discover **bikes stuck as reserved or in use** |
| Tester | Maria |
| Iteration | I3 |
| Timebox | 60 minutes |
| Jira task | [RIA-142](https://riaride.atlassian.net/browse/RIA-142) |
| Stories and business rules | RIA-54, RIA-55, RIA-90; BR6, BR10, BR11, BR13 |

**Why this area.** Bookings, trips and the bike lifecycle are state machines changed by guests, by telemetry and by scheduled jobs at the same time. A wrong interleaving leaves a bike nobody can use, and only some races have integration tests.

**Areas and risks to cover**

- Two guests booking or starting the same bike at once: one wins, the other gets a clear 409.
- One guest trying a second bike on the same pass (BR6).
- Ending a trip at a full hub, and at a hub that fills up during the request (BR10).
- An unlock the simulator never confirms (stop the simulator): the trip fails after 30 s, the pass stays inactive, the bike stays reserved until the booking expires (BR13, BR11).
- A booking that expires while its trip is starting.
- Ending the same trip twice, from two tabs.

**Out of scope.** Charges and overtime (Inês's charter); the operator screens.

**Setup**

- Build: `dev`
- Environment: local Compose stack with the simulator, `docker compose -f infra/compose.yaml --profile app --profile sim up -d --build`
- Users and data: two synthetic guests signed up with stay codes from `manager.centro`; hubs and bikes registered as `operator.rodaleve`
- Tools: two browser sessions, a REST client able to send parallel requests, `mosquitto_sub` on the telemetry topics, backend logs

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
