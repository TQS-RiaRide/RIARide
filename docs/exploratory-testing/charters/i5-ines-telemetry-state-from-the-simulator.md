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

Filled in after the session, with another member or at the iteration review.

| Field | Value |
|---|---|
| Session notes | <link to the Jira comment> |
| Time spent on the charter / off it / on setup | <for example, 40 / 5 / 15 min> |
| Bugs | RIA-<n> (<one line>) |
| New automated tests | <test class or PR> |
| Open questions | <for the Product Owner, or "none"> |
| Next charter | <area worth exploring next iteration, or "none"> |
