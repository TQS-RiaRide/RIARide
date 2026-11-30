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

To be filled in after the session.

| Field | Value |
|---|---|
| Session notes | |
| Time spent on the charter / off it / on setup | |
| Bugs | |
| New automated tests | |
| Open questions | |
| Next charter | |
