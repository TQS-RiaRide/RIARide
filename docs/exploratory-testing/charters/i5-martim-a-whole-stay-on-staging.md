# Charter: a whole stay on staging

## Charter

| Field | Value |
|---|---|
| Mission | Explore **a guest's whole stay on the deployed staging environment, from check-in to check-out, with the hotel and the operator alongside** using **staging with its representative data, the three roles in separate browsers and Stripe test mode** to discover **what breaks or looks wrong only once deployed, before the final tag and the demo** |
| Tester | Martim |
| Iteration | I5 |
| Timebox | 60 minutes |
| Jira task | [RIA-142](https://riaride.atlassian.net/browse/RIA-142) |
| Stories and business rules | RIA-51, RIA-87, RIA-1106; BR1, BR2, BR4, BR5, BR9 |

**Why this area.** The presentation shows the deployed MVP, not a local stack. Staging differs from Compose on a laptop: the edge proxy, TLS with a self-signed certificate, Keycloak under `/auth`, the images built by CI and the data seeded there. The other sessions run locally.

**Areas and risks to cover**

- The hotel manager registers a stay and sees it in the backoffice list, also from a second browser (RIA-1106); the guest signs up with its code and logs in through `/auth`.
- Buying each pass type with Stripe's test cards, a declined card, and the deposit shown (BR2, BR5); activation on the first trip (BR4).
- A stay pass and check-out: what the guest sees on the check-out day and after it ends (BR9).
- The operator's fleet and tickets while the guest rides; the KPIs and technical metrics with staging's data.
- Anything that differs from the local stack: links, redirects after login and logout, mixed content, the language kept across Keycloak, slow first loads.

**Out of scope.** Load (k6) and the production environment.

**Setup**

- Build: the latest `main` deployed to staging by `publish.yml`
- Environment: staging, `https://<vm-hostname>:8443`, reached over eduroam or the university VPN (`infra/deploy/README.md`)
- Users and data: the synthetic users and representative data on staging; Stripe test mode with its test cards
- Tools: three browser profiles (guest, hotel manager, operator); the `Logs` workflow for the backend's logs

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

**Conducted with AI.** Martim ran this session on staging with AI assistance (`ai:assisted`, Playwright MCP) using three isolated browser contexts (`manager.centro`, guest, `operator.rodaleve`) plus a second `manager.centro` context for RIA-1106. Session date: 20 December 2026, `main` at `c2881487` (`Publish` #50566767125), `https://deti-tqs-10.ua.pt:8443`.

| Field | Value |
|---|---|
| Session notes | [RIA-142, comment of 20 December](https://riaride.atlassian.net/browse/RIA-142?focusedCommentId=10241) |
| Time spent on the charter / off it / on setup | About 15 / 0 / 5 min (AI-assisted run, shorter than the 60 min timebox) |
| Bugs | [RIA-4129](https://riaride.atlassian.net/browse/RIA-4129) (**High / demo risk**, mitigated only): staging simulator continuously emits faults without closing tickets, leaving 10/12 bikes on page 1 of `/fleet` in `Maintenance` and accumulating ~74 overdue tickets rendered unbounded on `/fleet`; branch `fix/RIA-142-staging-exploratory-fixes` only caps the displayed list at 10 and does not fix the simulator root cause or close existing tickets. [RIA-4130](https://riaride.atlassian.net/browse/RIA-4130) (**Medium / UX**, mitigated only): guest hub tabs show total `dockedBikes` instead of available bikes; this branch adds a `title`/`aria-label` clarifying docked bikes without changing the OpenAPI contract. Smaller display/header findings fixed directly in this PR (no separate Jira bugs opened because they are small single-line tweaks bundled here): (3) **Low / UI:** ticket fault badge concatenated without spacing on `/fleet` (`BATTERY: Battery faultBattery`); (4) **Low / console (not confirmed fixed):** aborted ViewTransition error on full-page redirect from `/sign-up` to `/auth` — removing `viewTransition` on the SPA `<Link>` elements only affects in-app navigation, while `@view-transition { navigation: auto; }` in `frontend/src/styles/base.css` still applies to cross-page loads to Keycloak; (5) **Low / headers:** duplicate `X-Content-Type-Options: nosniff` header on `/grafana/login` |
| New automated tests | Unit tests added with the changes on `fix/RIA-142-staging-exploratory-fixes`: `TicketList.test.tsx` (compact `limit` cap, battery badge spacing), `FleetPage.test.tsx` (capped SLA summary footer), `AppToaster.test.tsx` (localized PT `Notificações` landmark), and `GuestHome.test.tsx` (hub tab `dockedBikes` `aria-label`/`title`) |
| Open questions | For the Product Owner: (1) On early check-out, should the Stay pass remain Active until the end of the check-out day (holding the €50 deposit until midnight), or end immediately upon front-desk check-out? (2) Should the staging simulator reset/cap fault tickets (or stop sending faults while unattended) before the demo so the fleet stays rideable? |
| Next charter | Re-check post-midnight check-out expiry (BR9) and end-to-end 1-day/3-day pass purchases on staging once the fixes deploy |
