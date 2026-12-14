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

**Run by an agent.** This session was run by Claude (`ai:assisted`) on Maria's charter, on 14 December 2026, with Playwright driving Chromium, keyboard only, in a window of 195 by 422 pixels (a 390-pixel phone at 200 % zoom), in Portuguese and English. It is not the member's own 60-minute session, which is still to do: a person finds what an agent does not look for. Build: `dev` at `df7c280b` with the fix of [PR #254](https://github.com/TQS-RiaRide/RIARide/pull/254) applied locally (`e57565ba`), since Keycloak 26.8.2 refuses guest sign-up without it; local Compose stack with `--profile app --profile sim` and `SPRING_PROFILES_ACTIVE=demo`. Nothing was posted to Jira: the findings below are for the team to open as bugs.

| Field | Value |
|---|---|
| Session notes | Below, under *Session notes* (not yet posted to the [RIA-142](https://riaride.atlassian.net/browse/RIA-142) task) |
| Time spent on the charter / off it / on setup | About 10 minutes on the charter. Setup shared with the other two agent sessions of the day |
| Bugs | None opened. One low-severity finding (F1) and two observations below |
| New automated tests | None yet. F1 fits a Playwright check that the route page has no horizontal scroll at 195 px |
| Open questions | One, below |
| Next charter | The same route flow with VoiceOver on a real phone, and the parts not covered |

### Results

| # | Risk in the charter | What happened |
|---|---|---|
| 1 | Routes list and a route's page with the keyboard | The list is reachable after the skip link; each route is one link. Enter opens the route, and the focus moves to its heading. The stops are a numbered list; the page links to the bikes at the start hub |
| 2 | From a route to booking a bike | *Ver as bicicletas em …* opens the guest home with that hub selected (`?hub=`), the focus on the page heading |
| 3 | Fixed bottom bar and focus (WCAG 2.4.11) | At 195 px the bar is 69 px high; the page keeps 76 px of scroll padding and 96 px under the content, and no focused control was behind the bar on the list, the route page or the bike list |
| 4 | Language switch in the middle of a route | Tab to the list and type `E`: the page, its title and the navigation turned to English at once, the focus stayed on the list; the route and hub names stay as written, as they are data |
| 5 | A route whose first hub has no bookable bike | With every available bike at Marés Praia put into maintenance, the route page says *Não há bicicletas para reservar em Marés Praia neste momento* (and *No bikes to book at Marés Praia right now* in English), and still links to the hub |
| 6 | A full hub when ending a trip | The end-of-trip dialog lists a full hub disabled, *Cheio agora*, so a guest cannot choose it. The case where the hub fills during the dialog is F2 of the [I4 session on the keyboard in Portuguese](i4-tomas-keyboard-only-booking-in-portuguese.md) |

### Findings

| ID | Severity | Finding |
|---|---|---|
| F1 | LOW | At 195 px the route page needs about 269 px: the heading, the start card and the list of stops are wider than the window, so the page scrolls sideways and the link *Ver as bicicletas em …* ends 77 px off the right edge. At 320 px, the width WCAG 1.4.10 asks for, nothing overflows. The guest home and the routes list do not overflow even at 195 px |

### Session notes

- The route page's title is *Rotas · RiaRide* for every route, without the route's name (WCAG 2.4.2 asks for a title that describes the page).
- The hub tab shows *Marés Centro 9* while the route page says six bikes can be booked there. The 9 counts the docked bikes and the 6 those that can be booked; the tab does not say so. Question for the Product Owner: should the tab show the bookable count?
- Not covered: a bike below 20 % at a stop (BR12) and the 409 with nearby hubs on screen (see row 6), because both need the simulator or the database edited while a person watches. The screen-reader part is the person's session.
- Keyboard findings of the I4 session on the same screens (F1 radio and tab lists without arrow keys, F2 the dialog) apply here too.
