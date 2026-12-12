# Charter: booking and riding with the keyboard only, in Portuguese

## Charter

| Field | Value |
|---|---|
| Mission | Explore **the guest flow from sign-up to the end of a trip, with a booking in advance** using **the keyboard only and the Portuguese interface** to discover **steps that cannot be reached or understood without a mouse, and text left in English** |
| Tester | Tomás |
| Iteration | I4 |
| Timebox | 60 minutes |
| Jira task | [RIA-142](https://riaride.atlassian.net/browse/RIA-142) |
| Stories and business rules | RIA-119, RIA-1098; BR1, BR6, BR10, BR11, BR12, BR13 |

**Why this area.** This is the iteration's keyboard-only guest session (QA Manual, section 3.4). Since I3 the guest home has changed: booking in advance, the held bike with its expiry, the language switch and the refusal messages. Booking also has a 15-minute hold and a 30-second unlock timeout, which the automated tests run on a fixed clock.

**Areas and risks to cover**

- Switching to Portuguese before signing in, and whether the choice carries over to Keycloak's login page and back (RIA-119).
- Sign-up with a stay code, buying a pass, booking a bike in advance and unlocking it, all with Tab, Shift+Tab, Enter, Space and Escape only: focus order, a visible focus, and focus after each dialog closes.
- Refusals read in Portuguese: a bike below 20 % (BR12), a second bike while one is in use (BR6), no valid pass, a full hub when ending the trip (BR10).
- The held bike: its expiry shown and announced, what happens when the 15 minutes run out with the page open (BR11), and an unlock that is never confirmed (BR13).
- Any text, date or amount still in English, or in the wrong format for Portugal.

**Out of scope.** The guest's dashboard: the pass, past trips and charges (RIA-117, RIA-118, Martim's session), and the backoffice.

**Setup**

- Build: `dev` after [PR #149](https://github.com/TQS-RiaRide/RIARide/pull/149) (demo data)
- Environment: local Compose stack with `SPRING_PROFILES_ACTIVE=demo` in `infra/.env`, `docker compose -f infra/compose.yaml --profile app --profile sim up -d --build`
- Users and data: a free stay code from the demo data; synthetic hotel manager from `infra/keycloak/create-dev-users.sh` for a new stay if needed; Stripe test mode with its test cards
- Tools: browser with the mouse put away, the simulator's logs (to stop confirming an unlock), database client (to lower a bike's battery)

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
