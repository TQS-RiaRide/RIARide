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

## Debrief of the agent run (14 December)

**Run by an agent.** This session was run by Claude (`ai:assisted`) on Tomás's charter, on 14 December 2026, with Playwright driving Chromium, with the keyboard only (Tab, Shift+Tab, Enter, Space, Escape and typing) and the Portuguese interface; text was typed into fields with Playwright's keyboard typing, and the page was inspected with the accessibility tree and script reads, never with a click. It is not the member's own 60-minute session, which is still to do: a person finds what an agent does not look for. Build: `dev` at `df7c280b` with the fix of [PR #254](https://github.com/TQS-RiaRide/RIARide/pull/254) applied locally (`e57565ba`), since Keycloak 26.8.2 refuses guest sign-up without it; local Compose stack with `--profile app --profile sim` and `SPRING_PROFILES_ACTIVE=demo`. Nothing was posted to Jira: the findings below are for the team to open as bugs.

| Field | Value |
|---|---|
| Session notes | Below, under *Session notes* (not yet posted to the [RIA-142](https://riaride.atlassian.net/browse/RIA-142) task) |
| Time spent on the charter / off it / on setup | About 15 minutes on the charter. About 20 minutes on setup (shared with the other two agent sessions of the day) |
| Bugs | None opened. Two findings of medium severity (F1, F2) and four low ones below, for the team to open |
| New automated tests | None yet. F1 and F2 each fit a Playwright test with axe plus a keyboard assertion in `e2e/` |
| Open questions | Two, below |
| Next charter | A person with VoiceOver on F1 and F2, and the parts of this charter that were not covered |

### Results

| # | Step | What happened |
|---|---|---|
| 1 | Switch to Portuguese before signing in | Tab to the language list and type `P`: the page is in Portuguese at once, `lang` is `pt`, the choice is kept. (In headless Chromium, ArrowDown on the list only opens it, as on a native list.) |
| 2 | Sign up with the stay code | Skip link, fields and button reached in a logical order, visible 2 px focus ring. A stay code typed in lower case was accepted. After the button, the page went to Keycloak's login with the e-mail filled in and the language still Portuguese |
| 3 | Log in | The login page is in Portuguese. There is no autofocus on the password, so the guest tabs four times to reach it. After login the focus moves to the page; the skip link works and moves to the main region |
| 4 | Buy a pass | The dialog opens with the focus on *Fechar* and the page behind hidden from assistive technology. Escape closes it and gives the focus back to the button. Paying failed because this stack has no Stripe test key: *Não foi possível concluir o pagamento. Tente novamente: não será cobrado duas vezes.*, in a live region, in Portuguese (RIA-191). A real purchase was not tried; the pass was inserted in the database, as in earlier sessions |
| 5 | Book a bike | Reaching the bike took 9 Tab stops across the hub tabs (F1). *Reservar* gives a toast and a card, *A EB-130 fica guardada para si durante 15 min, até às 08:55.* The hold shows its end time, not a countdown |
| 6 | Unlock | *Desbloquear* goes to the trip page at once, the focus on its heading, the timer running; the simulator confirmed the unlock within three seconds |
| 7 | End the trip | The dialog lists the hubs with free slots; a full hub is shown disabled with *Cheio agora*. A free hub chosen with Space, confirmed with Enter; the trip ends and the page says where and when |
| 8 | A hub fills while the dialog is open | Marés Praia's last slot was taken through the API after it was chosen. See F2 |

### Findings

| ID | Severity | Finding |
|---|---|---|
| F1 | MEDIUM | The pass type list, the end-of-trip hub list (both `role="radio"`) and the hub tabs (`role="tab"`) are plain buttons with no roving tab index: each one is a Tab stop, and the arrow keys do nothing. A keyboard user needs 9 Tab presses to cross the hub tabs and up to 9 more in the end-of-trip list, and Tab lands on the first, unchecked, radio instead of the checked one. WCAG 2.1.1 and the ARIA practices for radio groups and tabs |
| F2 | MEDIUM | In the end-of-trip dialog, when the chosen hub fills before *Terminar em …* is pressed, the dialog updates silently: the hub becomes disabled, the choice is cleared and the button disabled, with no message and nothing announced; the focus drops to the page body, outside the dialog. Tab forward leaves the dialog; Shift+Tab goes back in. The server's 409 *Hub full* with its nearby hubs (BR10) is never shown to the guest in this path |
| F3 | LOW | After *Reservar* and after ending a trip, the button that had the focus is removed and the focus falls to the page body. The toast is the only sign. Chromium keeps its tab position, so Tab still goes to the next control, but a screen reader gets no focus move |
| F4 | LOW | The text of a running trip is shown on an ended one: *Faltam 2 h 59 min das 3 h incluídas.* after *Terminada* |
| F5 | LOW | The browser console logs two errors on every normal guest page, the 404s of `/passes/current` and `/reservations/current` that mean "no pass" and "no reservation"; Keycloak's own page logs a 404 for its favicon. The 404s are by design, but they bury real errors in the console |
| F6 | LOW | Once, closing the buy-pass dialog with Escape left the focus on the main region, not on the button that opened it. Repeated once afterwards, the focus came back to the button, so it is probably tied to the list refreshing under the dialog |

### Session notes

- Wording to check by a Portuguese speaker: Keycloak's login says *Está hospedado num hotel Marés?*, and *hospedado* is Brazilian usage; *alojado* is the usual word in Portugal. The sign-up field hint says the code is on *o cartão do quarto*, while the business rules say the front desk gives it at check-in.
- Dates and amounts were in the Portuguese format (`15,00 €`, `20/12/2026`).
- Question for the Product Owner: where does the guest get the stay code, the room card or the front desk? The two texts differ.
- Question for the Product Owner: does the hold need a countdown or only its end time?
- Not covered: a bike below 20 % (BR12), a second bike while one is in use (BR6), a held bike expiring with the page open (BR11), an unlock the simulator never confirms (BR13), and the Portuguese texts of those refusals. They need the simulator stopped or the database edited, and were left to the person's session.

## Debrief of Tomás's session (21 December)

**Run by Tomás, AI-assisted.** An AI gave the step-by-step; Tomás ran every step in Brave, with the keyboard only and in Portuguese. Build: `main` at `61275173`; local Compose stack with `--profile app --profile sim` and `SPRING_PROFILES_ACTIVE=demo`. It was shorter than the 60 minutes of the charter.

| Field | Value |
|---|---|
| Session notes | [RIA-142, comment of 21 December](https://riaride.atlassian.net/browse/RIA-142?focusedCommentId=10242) |
| Time spent on the charter / off it / on setup | 18 minutes (01:04 to 01:22 UTC); setup not recorded |
| Bugs | MEDIUM: [RIA-4188](https://riaride.atlassian.net/browse/RIA-4188) (F1, partly fixed: the hub tabs now follow the arrow keys, the pass types and the end-of-trip hubs do not) and [RIA-3880](https://riaride.atlassian.net/browse/RIA-3880) (F2, already open from Maria's I5 session). LOW: [RIA-4189](https://riaride.atlassian.net/browse/RIA-4189) (F3), [RIA-4190](https://riaride.atlassian.net/browse/RIA-4190) (an expired booking is not announced), [RIA-4191](https://riaride.atlassian.net/browse/RIA-4191) (F4), [RIA-4192](https://riaride.atlassian.net/browse/RIA-4192) (F5) and [RIA-4193](https://riaride.atlassian.net/browse/RIA-4193) (stale pass card). F6 was not reproduced |
| New automated tests | None yet. The gaps are listed in the session notes and in the bugs |
| Open questions | Five, for the Product Owner, in the session notes: cancelling a booking, the booking's end after BR13, showing a bike below 20 % with its reason, where the guest gets the stay code, and a confirmation on *Sair* |
| Next charter | F1 and F2 with a screen reader |

It covered what the agent run had left out: BR6, BR11, BR12 and BR13 and the Portuguese texts of their refusals. All were refused as the rules say, in Portuguese and announced; only the end of a booking (BR11) is silent.
