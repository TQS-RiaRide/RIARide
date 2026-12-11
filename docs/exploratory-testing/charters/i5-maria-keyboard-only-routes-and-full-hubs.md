# Charter: suggested routes and a full hub, with the keyboard only

## Charter

| Field | Value |
|---|---|
| Mission | Explore **a guest following a suggested route and ending trips at its stops, including a full hub** using **the keyboard only, at 200 % zoom on a phone-sized window, in Portuguese and English** to discover **steps that cannot be reached, seen or understood without a mouse** |
| Tester | Maria |
| Iteration | I5 |
| Timebox | 60 minutes |
| Jira task | [RIA-142](https://riaride.atlassian.net/browse/RIA-142) |
| Stories and business rules | RIA-115, RIA-116, RIA-55; BR6, BR10, BR12 |

**Why this area.** This is the iteration's keyboard-only guest session (QA Manual, section 3.4). The suggested routes are new since the last keyboard sessions, and ending a trip at a full hub offers nearby hubs, which no keyboard session has tried yet.

**Areas and risks to cover**

- The routes list and a route's page: reaching each stop, the bikes bookable at the start, and going from a route to booking a bike, with Tab, Shift+Tab, Enter, Space and Escape only.
- Ending a trip at a stop whose hub is full (BR10): the refusal, the nearby hubs offered, choosing one, and where the focus goes after each step.
- The same flow at 200 % zoom on a phone-sized window: focused controls hidden behind the bottom navigation or off screen (WCAG 2.4.11).
- Switching language in the middle of the route: text, dates, distances and amounts left in the other language.
- A route whose first hub has no bookable bike, and a bike below 20 % at a stop (BR12).

**Out of scope.** Publishing routes from the backoffice, and the pass and charges (earlier sessions).

**Setup**

- Build: `dev` at the start of the session
- Environment: local Compose stack, `docker compose -f infra/compose.yaml --profile app --profile sim up -d --build`
- Users and data: the demo data (`SPRING_PROFILES_ACTIVE=demo` in `infra/.env`) and its published routes; a stay registered by a synthetic hotel manager, signed up with its code; Stripe test mode with its test cards
- Tools: browser with the mouse put away and the window at phone size; the operator's fleet dashboard or the API to fill a hub before ending a trip there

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
