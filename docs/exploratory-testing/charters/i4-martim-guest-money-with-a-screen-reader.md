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

**Run by an agent, without VoiceOver.** Claude (`ai:assisted`) ran this session on 21 December 2026, not the member's 60-minute session. An agent cannot drive VoiceOver, so it read what a screen reader receives: the Playwright accessibility tree of the guest pages in demo mode (`npm run dev:demo`, English and Portuguese), the guest components and the translation files, and the amounts the local backend returns for the demo guest through the API. It did not log in through Keycloak, so the live pages with the demo guest's real pass and overtime trip were not looked at. The VoiceOver part is still to do.

| Field | Value |
|---|---|
| Session notes | Below. To be posted on [RIA-142](https://riaride.atlassian.net/browse/RIA-142) |
| Time spent on the charter / off it / on setup | About 15 / 0 / 30 min (two `down -v` resets of the local stack: a stale volume, then a backend image whose migrations no longer matched it; one frontend image rebuild) |
| Bugs | Five findings below (one medium, four low), not raised as Jira bugs: all five are fixed in the pull request of branch `fix/RIA-142-guest-money-screen-reader-findings` |
| New automated tests | `PassCard.test.tsx` (a closed pass does not say "It starts on your first ride"), `TripsPage.test.tsx` (duration with units, withheld deposit text, overtime blocks in the charges) and `TripPage.test.tsx` (overtime in the pass's currency), committed before the fixes |
| Open questions | For the Product Owner: when the deposit is `WITHHELD`, should the guest be told why (a problem reported on the bike, overtime unpaid)? |
| Next charter | The same pages, live, with VoiceOver in Safari, for a stay pass on its check-out day, a trip whose pass expired during it (BR8) and a refused refund |

### Findings

| # | Where | What happens | Expected | Severity | Fixed |
|---|---|---|---|---|---|
| 1 | Pass card, closed pass (`PassCard.tsx`) | The card shows the heading "Pass ended" and under it "It starts on your first ride." (`pass.noneBody`, the text of a guest with no pass) | A text for an ended pass, for example "Your pass has ended. Buy a new one to ride again" | Medium | Yes |
| 2 | Trips list (`TripsPage.tsx`) | The duration is a bare clock, "1:24:00", with no unit. A screen reader reads it as a number or a time of day. `formatDuration`, which gives "1h 24m" and "1 h 24 min", is used on the trip page but not here | Duration with units, as on the trip page | Low | Yes |
| 3 | Charges, a withheld deposit | The row says "Deposit" and "Withheld" (PT "Não devolvida") and nothing else; the guest cannot tell why it was kept (BR5) | The reason, or a pointer to where to ask | Low | Partly: the row says to ask the front desk; the reason itself stays a question for the Product Owner |
| 4 | Charges, overtime | The row says "Overtime, bike EB-112 · Charged · €4.00". The reason (a trip over 3 h, or time after the pass expired, BR7, BR8) and the 15-minute blocks are only on the trip page | The same one-line explanation as the trip page, or a link to the trip | Low | Yes |
| 5 | Trip page, overtime charge (`TripPage.tsx`) | The amount is formatted with a hard-coded `'EUR'`, while the trips list uses the currency of the guest's pass | One source for the currency | Low | Yes |

Smaller observations: the list rows put "→" before the end hub in the visible text; the accessible name is "EB-520 → Marés Praia 20/12/2026, 01:15 1:24:00", so a screen reader says "right arrow" or nothing (the chevron icon is `aria-hidden`, correctly); the trips list shows the date of the request, not of the start.

What worked: dates and money follow the language ("Dec 20, 2026, 1:15 AM" and `€`, "20/12/2026, 01:15" in Portuguese) and use Vila Ria's time zone; a stay pass that ends at 00:00 is shown as "end of day" of the day before (BR9), not as "00:00" of the next; the page has one `h1` and a `h2` per section ("Trips", "Charges"), each list in a labelled region; the empty states are real text ("No charges", "No pass yet"); the language switch retitles the page ("As suas viagens · RiaRide") and every label I saw was translated; the skip link goes to `main`; focus is on the `h1` after the route change; the overtime of the demo guest's 3 h 20 min trip is 2 blocks of 15 minutes and €4.00 (BR7), the same amount the API returns.

### Session notes

- Local stack rebuilt (`down -v`, Keycloak users, backend client secret, `--profile app --profile sim`, `SPRING_PROFILES_ACTIVE=demo`). The demo guest, through the API: a stay pass, `ACTIVE`, €40.00 with a €50.00 deposit held, valid until 5 January 2027 00:00 UTC; two ended trips, one with 2 overtime blocks, €4.00, `CHARGED`.
- Guest home in demo mode: "Good morning, Sophie." as `h1`, a "No pass yet" region, hub tabs with "12 bikes docked" labels, a filter toolbar, "+2 unavailable" as a list item, a labelled pagination.
- Not covered: the live pass card of an active stay pass, an unpaid overtime, a refused refund, a guest with many trips (pagination of 8 was seen only in the code), VoiceOver itself.
