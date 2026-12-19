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

## Session of 19 December (Maria)

Run by Maria in her own Chrome, keyboard only, at 200 % zoom in the narrowest window, in Portuguese and English. Claude proposed the directions at each checkpoint and Maria followed its recommended order; Claude gave the commands and wrote these notes from Maria's reports and screenshots, and Maria ran every step. Claude first tried to drive the browser itself, but the built-in browser pane could not reach Keycloak, so the app never got past "A verificar a sessão…".

```
Charter: Suggested routes and a full hub, with the keyboard only (I5)
Tester / date / duration: Maria / 19 December 2026 / 31 min (15:12 to 15:43 UTC)
Build (commit) and environment: dev 056de4c3; local Compose stack (app and sim profiles) with the demo data; Chrome at 200 % zoom in the narrowest window
What I covered: the routes list, a route and its stops, from a route to booking and unlocking; ending a trip at a full stop (Mercado do Peixe) and at a hub that filled while the end-of-trip dialog was open; switching language on the route page, during a trip and with the end-of-trip dialog open; BR12 at 20 % and below; a route whose first hub has no bookable bike; a guest sign-up with a stay code; a guest with no pass booking from a route; Esc, Shift+Tab and focus return in every sheet; reflow at 200 %.
Passed: every step reachable with Tab, Shift+Tab, Enter and Esc; focus stays in the dialogs and returns to the control that opened them; a full hub is listed last as "Cheio agora" and cannot be chosen; the end-of-trip list refreshes on its own; the language switch keeps the focus and changes dates ("19/12/2026, 15:34" / "Dec 19, 2026, 3:34 PM"); a bike at 20 % can be booked and bikes at 12, 15 and 18 % cannot, and the route's count matches the list; the route page says "Não há bicicletas para reservar em Marés Salinas neste momento" in both languages; sign-up errors are announced and the focus moves to the field; a guest with no pass gets the pass sheet with the focus on its close button.
Findings: MEDIUM ending a trip at a hub that filled after it was chosen is refused in silence: on Enter the list marks the hub full and the confirm button is disabled, with no message, and the focus stays on the disabled button (WCAG 4.1.3; confirms F2 of the I4 agent run on Tomás's charter). LOW in Portuguese at 200 % the route page (its start card) and the trips page are wider than the window and scroll sideways; the English route page fits (WCAG 1.4.10; confirms F1 of the agent run below). LOW the guest's bottom bar has four items in a three-column grid, so "Rotas" wraps to a second row and is half cut off on the route page. LOW a hub with no bookable bike shows only "+7 indisponíveis", which cannot be opened, with no reason and no other hub suggested, while its tab still says 7.
Observations: the keyboard skips a full hub in the end-of-trip list (it is disabled), so a screen reader user does not hear that the route's stop is full; the end-of-trip list is every hub in alphabetical order, full ones last, with no distance; sighted guests see the battery only as a bar and a range in km (the percentage is in the accessible text only); the end-of-trip button says "Escolha uma estação" in Portuguese and "Choose a hub" in English; a hub tab counts docked bikes, not bookable ones; a trip with no overtime shows no amount in the list or in its detail; restarting the simulator resets the batteries to its seed.
Bugs opened: RIA-3880 (medium, trip end refused in silence), RIA-3881 (low, pages scroll sideways in Portuguese), RIA-3882 (low, bottom bar wraps), RIA-3883 (low, hub with no bookable bike has no explanation). Created and linked to RIA-142 by Claude at Maria's request, a declared exception to QA Manual 6.4
Test gaps (new tests): a Playwright check that a trip ended at a hub that filled after it was chosen announces the refusal (role alert or status); a reflow check of the route and trips pages in Portuguese at 320 CSS pixels.
Questions for the Product Owner: should the end-of-trip list show the nearby hubs by distance, as the charter assumed? Should a guest see why a bike is unavailable (low battery)? Should a hub tab count the bookable bikes? Should a trip with no overtime show its amount (0,00 €)?
AI use: Claude proposed the directions, gave the commands and wrote the notes from my reports; I ran every step.
```

## Debrief of the agent run (14 December)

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
