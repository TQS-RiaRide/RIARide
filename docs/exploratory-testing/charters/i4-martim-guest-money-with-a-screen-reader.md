# Charter: the guest's pass, trips and charges with a screen reader

## Charter

| Field | Value |
|---|---|
| Mission | Explore **the guest's dashboard: the pass, past trips, overtime and the deposit refund** with **VoiceOver and the demo guest** to discover **amounts or dates that are wrong, unclear or not announced, and charges the guest cannot explain** |
| Tester | Martim |
| Iteration | I4 |
| Timebox | 60 minutes |
| Jira task | [RIA-142](https://riaride.atlassian.net/browse/RIA-142) |
| Stories and business rules | RIA-117, RIA-118, RIA-114; BR2, BR5, BR7, BR8, BR9 |

**Why this area.** These screens show the guest what they paid and why. They mix amounts, dates and states from several modules, and the screen reader part of the I3 keyboard-only session is still to do. Automated axe checks find missing labels, not whether an amount makes sense when it is read aloud.

**Areas and risks to cover**

- Until when the pass is valid, for each pass type and for a stay pass whose check-out is today (BR2, BR9): what is shown and what VoiceOver reads.
- A trip with overtime, a trip whose pass expired during it (BR8), and an overtime charge that is pending, paid or unpaid (BR7): whether the guest can tell why they were charged.
- The deposit: charged, refund requested, refunded, and kept (BR5).
- A guest with no pass and no trips, and a guest with many trips: empty states and long lists.
- Headings, landmarks, tables and status changes announced by VoiceOver, in Portuguese and in English, with currency and dates in each language's format.

**Out of scope.** Buying a pass and starting or ending a trip (Tomás's keyboard-only session this iteration).

**Setup**

- Build: `dev` after [PR #149](https://github.com/TQS-RiaRide/RIARide/pull/149) (demo data)
- Environment: local Compose stack with `SPRING_PROFILES_ACTIVE=demo` in `infra/.env`, `docker compose -f infra/compose.yaml --profile app --profile sim up -d --build`
- Users and data: the demo guest linked by `infra/keycloak/create-dev-users.sh`, with its active pass and past month of trips; Stripe test mode
- Tools: Safari with VoiceOver, keyboard, database client (to check amounts), backend logs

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
