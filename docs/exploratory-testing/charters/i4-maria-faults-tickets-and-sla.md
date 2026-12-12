# Charter: faults from telemetry, tickets and the SLA

## Charter

| Field | Value |
|---|---|
| Mission | Explore **the maintenance flow from a fault reported over MQTT to a closed ticket** with **the simulator, `mosquitto_pub` and the operator's and technician's screens** to discover **duplicate or lost tickets, bikes left in the wrong state, and wrong SLA marks** |
| Tester | Maria |
| Iteration | I4 |
| Timebox | 60 minutes |
| Jira task | [RIA-142](https://riaride.atlassian.net/browse/RIA-142) |
| Stories and business rules | RIA-97, RIA-95, RIA-92, RIA-93, RIA-94; BR12 |

**Why this area.** A ticket can now be opened by the platform itself, from a message the simulator sends once and at random. It changes the bike's state, and the SLA mark depends on a scheduled job and the clock. Messages arriving twice, late or during a trip are hard to cover in automated tests.

**Areas and risks to cover**

- The same fault message sent twice, and the same fault code sent again with a new message id while its ticket is open: one ticket only (RIA-97).
- Two different faults for the same bike, and a fault for a bike in use: the trip goes on, and the bike goes to maintenance when it ends.
- A fault for an unknown or retired bike, and a malformed message: nothing opened, nothing stuck, the subscriber keeps working.
- A ticket assigned to a technician, closed, and the same fault reported again afterwards: a new ticket opens.
- A ticket open past its 24-hour deadline, and one closed exactly at it: the out-of-SLA mark on the dashboard and on the tickets page (RIA-95), and how they count in the KPIs.
- The bike's state and battery after the ticket is closed: whether it can be booked again (BR12).

**Out of scope.** The hotel KPIs screen and the operator's register and deactivate flows.

**Setup**

- Build: `dev` (RIA-97 is merged); the SLA mark from the branch of [PR #174](https://github.com/TQS-RiaRide/RIARide/pull/174) if it is not merged yet
- Environment: local Compose stack, `docker compose -f infra/compose.yaml --profile app --profile sim up -d --build`, with the demo data
- Users and data: synthetic operator and technician from `infra/keycloak/create-dev-users.sh`; fault messages that follow `contracts/mqtt/`
- Tools: browser, `mosquitto_pub` and `mosquitto_sub`, database client (to move a ticket's deadline), backend and simulator logs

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
