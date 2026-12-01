# Charter: pass activation, expiry and overtime

## Charter

| Field | Value |
|---|---|
| Mission | Explore **pass activation, expiry and overtime** around the 3-hour limit, the end of a 1-day pass and check-out, with **Stripe test mode and the simulator**, to discover **wrong charges and passes left open or closed too early** |
| Tester | Inês |
| Iteration | I3 |
| Timebox | 60 minutes |
| Jira task | [RIA-142](https://riaride.atlassian.net/browse/RIA-142) |
| Stories and business rules | RIA-87, RIA-88, RIA-89; BR2, BR4, BR5, BR7, BR8, BR9 |

**Why this area.** The time rules of I3 decide what the guest pays. They depend on the clock, on telemetry confirming the unlock and on Stripe, which the unit tests replace with fixed clocks and stubs.

**Areas and risks to cover**

- Activation on the first confirmed unlock (BR4), not at purchase or at a failed unlock (BR13).
- A trip just over 3 h: overtime in 15-minute blocks (BR7), and its retry when the charge fails.
- A pass that expires during a trip (BR8): the trip goes on, the time after expiry is overtime.
- A 1-day pass that expires with no trip in progress: closed, deposit handled (BR5), new trips refused.
- A purchase when Stripe refuses: no pass or payment left half-created.

**Out of scope.** The web UI.

**Setup**

- Build: backend from the branch of [PR #95](https://github.com/TQS-RiaRide/RIARide/pull/95) (RIA-89 on RIA-88 and `dev`), simulator from [PR #103](https://github.com/TQS-RiaRide/RIARide/pull/103)
- Environment: local Compose stack, `docker compose -f infra/compose.yaml --profile app --profile sim up -d --build`
- Users and data: synthetic users from `infra/keycloak/create-dev-users.sh`; the simulator's 5 hubs and 12 bikes registered through the API; Stripe placeholder test key
- Tools: REST client, database client (to move trip and pass times), backend and simulator logs

## Debrief

| Field | Value |
|---|---|
| Session notes | [RIA-142, comment of 28 November](https://riaride.atlassian.net/browse/RIA-142?focusedCommentId=10101) |
| Time spent on the charter / off it / on setup | Not recorded; setup included finding RIA-190 |
| Bugs | [RIA-190](https://riaride.atlassian.net/browse/RIA-190): the simulator rejected every UNLOCK (timestamps with nanoseconds), so no trip could start on the stack; fixed in [PR #103](https://github.com/TQS-RiaRide/RIARide/pull/103). [RIA-191](https://riaride.atlassian.net/browse/RIA-191): a Stripe authentication failure was shown as a declined card and left overtime unpaid; fixed in [PR #104](https://github.com/TQS-RiaRide/RIARide/pull/104) |
| New automated tests | The backend's real UNLOCK command parsed by the simulator, with nanoseconds (PR #103); a Stripe authentication failure answers 503 on purchase and leaves the overtime charge to be retried (PR #104) |
| Open questions | A trip refused for lack of a valid pass answered 403. Product Owner answer: 409 Conflict, as 403 is kept for "your role may not call this" |
| Next charter | Check-out of a stay pass (BR9): in this charter, but not reached in the session |

Everything else matched the rules: activation at the confirmed unlock with expiry 24 h later, 2 overtime blocks for a 3 h 20 trip, 3 blocks for 30 min after a pass expired mid-trip, a failed charge retried a minute later, and an expired 1-day pass closed by the job with new trips refused.
