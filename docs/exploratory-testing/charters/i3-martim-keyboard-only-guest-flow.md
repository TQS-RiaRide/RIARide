# Charter: guest flow with the keyboard only

## Charter

| Field | Value |
|---|---|
| Mission | Explore **the guest flow** with **the keyboard only and a screen reader, in Portuguese and English** to discover **accessibility barriers and unclear errors** |
| Tester | Martim |
| Iteration | I3 |
| Timebox | 60 minutes |
| Jira task | [RIA-142](https://riaride.atlassian.net/browse/RIA-142) |
| Stories and business rules | RIA-86, RIA-189; BR1 |

**Why this area.** This is the keyboard-only session QA Manual section 3.4 requires each iteration. axe checks only part of WCAG 2.1 AA; focus order, focus traps, keyboard access to custom controls and the wording of errors need a person.

**Areas and risks to cover**

- Keycloak login, password reset and sign-up with a stay code, drawn with the RiaRide theme: every field and link reachable with Tab, visible focus, errors announced.
- Sign-up with a wrong, expired or already used stay code (BR1): is the error clear in both languages?
- Buying a pass, finding a bike by hub and type, starting and ending a trip, with no mouse.
- Dialogs and menus: focus moves in and returns when they close; Escape closes them.
- The language switch: everything translated, nothing in the other language, nothing cut off.
- The same flow with VoiceOver: headings, landmarks, button names, status messages.

**Out of scope.** Operator and hotel manager screens; colour contrast (axe checks it).

**Setup**

- Build: `dev`, which has the guest screens and the Keycloak theme since [PR #87](https://github.com/TQS-RiaRide/RIARide/pull/87), against the real backend
- Environment: local Compose stack, `docker compose -f infra/compose.yaml --profile app --profile sim up -d --build`
- Users and data: a stay registered by `manager.praia` for a fictional guest; Stripe test mode
- Tools: browser with the keyboard only, VoiceOver, browser zoom at 200 %

## Debrief

**Run by an agent.** This session was run by Claude (`ai:assisted`), driving the browser with keyboard events only, on Martim's request; Martim reviews the findings and runs the VoiceOver part, which an agent cannot do. Session date: 30 November 2026.

| Field | Value |
|---|---|
| Session notes | Below, under *Session notes*. To be posted on [RIA-142](https://riaride.atlassian.net/browse/RIA-142) |
| Time spent on the charter / off it / on setup | About 25 minutes on the charter (an agent moves faster than a person, so the 60-minute timebox was not used up); about 15 minutes on setup (see *Setup notes*) |
| Bugs | Eight findings, below. Not yet raised in Jira |
| New automated tests | None yet. Suggested: a Vitest test that each `Sheet` moves focus inside when it opens (findings 1 and 2), and an axe or Playwright check at a 512 px wide viewport for focus hidden under the bottom bar (finding 3) |
| Open questions | Should a stay code that is already used say so and offer *Log in*, or keep the generic "not valid" message so codes cannot be probed? |
| Next charter | The VoiceOver half of this charter (headings, landmarks, announcements of page changes); the native language `select` with a real keyboard; sign-up in Keycloak's own pages (password reset) |

### Setup notes

- Build `dev` at `93f66f8`, local Compose stack with `--profile app --profile sim`.
- The PostgreSQL volume held migrations V10 to V13 from another branch, so the backend refused to start (Flyway checksum mismatch). The volumes were reset (`down -v`).
- After the reset, `KEYCLOAK_BACKEND_CLIENT_SECRET` had to be copied from the re-imported realm by hand, or guest sign-up fails.
- `dev` has no hubs or vehicles. Hubs and the simulator's 12 vehicles were registered through the API as `operator.rodaleve`. The hub ids differ from the ones in `simulator/src/riaride_simulator/fleet.json`, which says they "must match the platform's seed data", but there is no seed data. Telemetry still arrived, matched by vehicle code.
- `infra/.env` had no Stripe test key, so the pass purchase failed (correctly, with an announced error). A 1-day pass was inserted in the database to go on with the trip.
- Stays registered as `manager.praia`: two synthetic guests at Marés Praia.

### Findings

| # | Where | What happens | Expected | Severity |
|---|---|---|---|---|
| 1 | Buy pass sheet (`BuyPassSheet`) | When the sheet opens, focus stays on *Buy a pass* behind it. Tab goes on through the page (bike code, hubs, bikes, nav) and only reaches the sheet after the bottom nav. Once inside, focus is trapped correctly and Escape closes it | Focus moves into the sheet when it opens (WCAG 2.4.3) | High |
| 2 | End trip sheet (`EndTripSheet`) | Same as 1 | Same as 1 | High |
| 3 | Guest home at 200 % zoom (512 × 384 viewport) | Tabbing to the last *Unlock* button leaves it fully behind the fixed bottom nav (button top 319 px, nav top 315 px); the page does not scroll it into view | The focused control is not hidden (WCAG 2.4.11); for example `scroll-padding-bottom` the height of the nav | High |
| 4 | Sign-up, empty submit | All three fields get `aria-invalid="true"`, but the only message is "Enter a valid email address", and it is also added to the `aria-describedby` of the stay code and password fields. A screen reader on the stay code field reads the email error | One message per invalid field, each tied to its own field | Medium |
| 5 | Sign-up hint (`landing.json`, `stayCodeHint`) | The hint says "e.g. PRAIA-7K4Q", but stay codes are 8 characters without a hyphen (`QJQQHMK5`), and `QJQQ-HMK5` is rejected as not valid | The example matches the real format, or the hyphen is ignored | Medium |
| 6 | Sign-up, then Keycloak login | Signing up in Portuguese leads to the Keycloak login page in English, with no message that the account was created and the email not filled in | The login page keeps the language (`ui_locales`) and confirms the account | Medium |
| 7 | Every route | The document title is always "RiaRide", and after each route change (sign-up, trip page) focus is left on `body` with nothing announced | A title per page (WCAG 2.4.2) and focus moved to the page heading or the change announced | Medium |
| 8 | Portuguese texts (`guest.json`, `command.json`) | The landing page says *estação*; the guest pages say *hub* ("Ainda não há hubs para mostrar", "Escolha um hub") and the hub tab list is labelled "Hubs" | One term in Portuguese | Low |

Smaller observations: the hub chips use `role="tab"` but arrow keys do nothing and there is no tab panel; the pass options are `role="radio"` but each is a separate Tab stop; the sign-up page has no language switch; the active pass card says "24 hours from your first trip" but not when it ends; a finished trip still shows "2 h 59 min left of the 3 h included"; on the Keycloak login page *Forgot password?* comes before the password field in Tab order; the trip row uses a bare "→" that a screen reader reads as "right arrow".

What worked: a skip link to `#main` on the signed-in pages; a visible 2 px focus outline on every button and link; labels on all form fields; `lang` changes with the language; the payment failure, the wrong stay code and the trip end are announced (`role="alert"`, `aria-live`); Escape closes both sheets; sign-up accepts a lowercase code; the whole flow (sign up, log in, choose a hub, unlock, end at a hub, trips and charges, log out) can be done with the keyboard alone.

### Session notes

- Landing page (EN): Tab order language, *Log in*, *Create an account*, *I have an account*, *Log in to the backoffice*; outline visible on each. No skip link on this page.
- Language select: the agent could not change the native `select` with arrow keys or typing in the browser pane (a tooling limit); it used a form fill. To check by hand.
- Portuguese: everything translated, `lang="pt"`.
- Sign-up: empty submit (finding 4); `WRONG123` gives "Este código de estadia não é válido. Confirme-o na receção." as `role="alert"`, but the field is not marked invalid and focus stays on the password; `z9v4pjqa` in lowercase is accepted.
- Login in Keycloak: English (finding 6); fields labelled; login with the keyboard works.
- Guest home: hub tabs with Enter, list updates, URL gets `?hub=`; unlock EB-108 at Marés Salinas, trip page opens in about a second (unlock confirmed by the simulator).
- End trip at Marés Praia: free slots shown per hub (BR10); toast "Viagem terminada em Marés Praia." announced; focus back on `main`.
- Trips page (EN): trip, 1-day pass €10.00 and €50.00 deposit *Held*; `aria-current="page"` on the nav.
- 200 % zoom: no horizontal scroll on the page; finding 3.
- Used stay code: same generic message (open question). Hyphenated code rejected (finding 5).
