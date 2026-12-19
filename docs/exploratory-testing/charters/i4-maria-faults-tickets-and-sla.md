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
Charter: Faults from telemetry, tickets and the SLA (I4)
Tester / date / duration: Maria / 19 December 2026 / 42 min (12:52 to 13:34 UTC)
Build (commit) and environment: dev 9645e19d; local Compose stack (app and sim profiles) with the demo data
What I covered: duplicate fault messages (same id, same code with a new id); two faults on one bike; a fault on a bike in use and the end of that trip; faults for an unknown bike, a retired bike and malformed payloads; assign and close with two open tickets on one bike; a fault after a close; the SLA job past a deadline; a close just before and just after a deadline; the hotel KPIs.
Notes and observations:
- Passed: the same message twice and the same code with a new id open one ticket; the bike goes to MAINTENANCE.
- Passed: a fault on a bike in use opens the ticket, the trip goes on (maintenance_pending), and the bike goes to MAINTENANCE when the trip ends.
- Passed: unknown bike (EB-999), retired bike (EB-106) and two malformed payloads open nothing; the next valid fault still opens a ticket, so the subscriber keeps working.
- Passed: with two open tickets, closing one keeps the bike in MAINTENANCE; it is AVAILABLE only after the last one is closed.
- Passed: closed 2 min before the deadline, not marked; closed 19 s after it, marked out of SLA at the close.
- Two different fault codes open two tickets on the same bike, each with its own SLA (question below).
- EB-129 is in MAINTENANCE with no ticket at all, so it is outside the SLA and repair-time KPIs (question below).
- The operator could open a manual BRAKES ticket while an automatic BRAKES ticket was open on the same bike, with no warning.
- The battery of EB-102 rose from 81 % to 90 % during a trip (simulator data; BR12 relies on it).
- Local stack: the technician list fails ("Não é possível listar os técnicos agora") until infra/keycloak/backend-client-secret.sh is run and the backend restarted; only e2e/README.md says so.
Bugs opened: RIA-3831, RIA-3832, RIA-3833, RIA-3834
Test gaps (new tests): the out-of-SLA time shown on the tickets page; the demo data loaded twice; the KPI month list including the current month.
Questions for the Product Owner: one ticket per fault code on one bike, or one per bike? May the operator put a bike in maintenance without a ticket? Is "availability against the SLA" the share of tickets closed within 24 h, as the KPI page defines it?
```

## Debrief

Filled in after the session, with another member or at the iteration review.

| Field | Value |
|---|---|
| Session notes | Session sheet above, also posted as a comment on [RIA-142](https://riaride.atlassian.net/browse/RIA-142) |
| Time spent on the charter / off it / on setup | 42 / 5 / 15 min. Session shorter than the 60-minute timebox: every area of the charter was covered |
| Bugs | RIA-3831 MEDIUM: "Fora do SLA desde" shows when the SLA job marked the ticket, not the deadline (EB-124: deadline 7/12, shown "desde 12/12", while the hours late count from 7/12) (RIA-95). RIA-3832 MEDIUM: the demo data is loaded twice: 52 tickets, 34 distinct; guests `guest.pastN` and `guest.pastN.202611` (RIA-124). RIA-3833 MEDIUM: on 19 December the KPI month list offers only November 2026. RIA-3834 LOW: invalid fault events are logged as "Invalid telemetry message on …/events" |
| New automated tests | The three test gaps in the session sheet, with the fixes |
| Open questions | The three questions in the session sheet |
| Next charter | The same flow on staging, after a backend restart, to see how far the out-of-SLA mark lags |
| AI use | Claude prepared the commands for each block and wrote these notes from the tester's terminal output and screens; the tester ran every step. The four bugs were created and linked to RIA-142 in Jira by the agent at the tester's request, a declared exception to QA Manual 6.4 (agents only comment with a PR link and move stories); each bug's description says so |
