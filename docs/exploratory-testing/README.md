# Exploratory testing

Unscripted, chartered test sessions that complement the automated tests (QA Manual, section 5.6). Automated tests check what the team already expects; a session looks for what nobody wrote a test for: odd states, races, unclear errors, accessibility barriers and gaps between the business rules and the running system.

## Rules

- **Who and when:** from I3, each member runs one 60-minute session per iteration. At least one session per iteration uses the guest flow with the keyboard only (QA Manual, section 3.4).
- **Charter first:** every session follows a written charter, agreed before the session. A charter states a mission in the form *Explore <target> with <resources> to discover <information>* ([template](charter-template.md)).
- **Timebox:** 60 minutes of testing. Setup that runs long (building the stack, registering data) is noted in the debrief, not taken from the 60 minutes.
- **Synthetic data only:** users from `infra/keycloak/create-dev-users.sh`, Stripe test mode, the fictional hotels and stays of the domain. No real personal data, card numbers or keys in charters, notes or screenshots.

## Choosing charters

At iteration planning the QA Engineer proposes one charter per member, and the team agrees on them. Charters go where risk is highest:

1. stories finished this iteration, especially the ones with time or money in them (BR2, BR4, BR5, BR7, BR8, BR9);
2. integrations behind adapters: the simulator over MQTT (BR12, BR13) and Stripe;
3. concurrency and state machines: the bike lifecycle, bookings, trips (BR6, BR10, BR11);
4. roles and access: what each Keycloak role can see and change;
5. the web UI in both languages, with the keyboard only and with a screen reader;
6. areas where earlier sessions or bugs found problems.

A member does not explore their own story when another charter is available, so the session brings fresh eyes.

## Running a session

1. Copy [`charter-template.md`](charter-template.md) to `charters/i<n>-<member>-<topic>.md` and fill in the charter.
2. Prepare the environment (Compose stack with `--profile app --profile sim`, or staging from I3) and the data the charter needs.
3. Test for 60 minutes, taking notes as you go: what you tried, what you saw, what surprised you.
4. Post the session sheet as a comment on the iteration's Jira task (RIA-142 for I3 to I5).
5. Fill in the debrief in the charter file and link the Jira comment.

## Findings

- **Defect:** a Jira bug, linked to the iteration's task (*relates to*) and to the story it affects, with steps to reproduce, the build and the expected result. The fix comes with an automated test that fails before it.
- **Gap in the automated tests:** a new test, in the fix's pull request or in its own task.
- **Question about a business rule:** asked to the Product Owner in the Jira task; the answer is recorded there and, if it changes a rule, in the Gherkin scenarios at grooming.

## Where things live

| What | Where |
|---|---|
| Process | this file |
| Charter template | [`charter-template.md`](charter-template.md) |
| Charters and debriefs | [`charters/`](charters/), one file per session |
| Session notes | comments on the iteration's Jira task: [RIA-142](https://riaride.atlassian.net/browse/RIA-142) for I3 to I5 |
| Bugs | Jira bugs linked to that task |

## Charters

### I3

| Member | Charter | Status |
|---|---|---|
| Inês | [Pass activation, expiry and overtime](charters/i3-ines-pass-expiry-and-overtime.md) | Done: RIA-190, RIA-191 |
| Maria | [Trips under contention](charters/i3-maria-trips-under-contention.md) | Done by an agent through the API: no bugs |
| Martim | [Guest flow with the keyboard only](charters/i3-martim-keyboard-only-guest-flow.md) | Keyboard part done by an agent; the VoiceOver part was not run |
| Tomás | [Roles and the bike lifecycle](charters/i3-tomas-roles-and-bike-lifecycle.md) | Agent run (about 25 min) through the API, not the member's 60-minute session, which was not run: no bugs, three questions for the Product Owner |

### I4

| Member | Charter | Status |
|---|---|---|
| Inês | [The hotel backoffice, its rules and its KPIs](charters/i4-ines-hotel-backoffice.md) | Agent run (about 15 min), not the member's 60-minute session, which was not run: RIA-1130, RIA-1131, RIA-1132, RIA-1133 |
| Maria | [Faults from telemetry, tickets and the SLA](charters/i4-maria-faults-tickets-and-sla.md) | Done by the member on 19 December (42 min, AI-assisted notes): RIA-3831, RIA-3832, RIA-3833 (medium), RIA-3834 (low), three questions |
| Martim | [The guest's pass, trips and charges with a screen reader](charters/i4-martim-guest-money-with-a-screen-reader.md) | Agent run on 21 December (about 15 min, no VoiceOver, no Keycloak login: demo mode, code and API), not the member's 60-minute session, which was not run: one medium (closed pass card says "It starts on your first ride"), four low |
| Tomás | [Booking and riding with the keyboard only, in Portuguese](charters/i4-tomas-keyboard-only-booking-in-portuguese.md) (this iteration's keyboard-only guest session) | Agent run in Playwright (about 15 min), not the member's 60-minute session, which was not run: two medium findings (radio and tab lists without arrow keys, the end-of-trip dialog when a hub fills), four low |

### I5

| Member | Charter | Status |
|---|---|---|
| Inês | [The bike's state from telemetry](charters/i5-ines-telemetry-state-from-the-simulator.md) | Agent run (about 10 min) and a session conducted by Inês with AI (about 22 min), not the member's 60-minute session, which was not run: RIA-1134, RIA-1135, RIA-1136, RIA-1137, RIA-1158, RIA-1159 |
| Maria | [Suggested routes and a full hub, with the keyboard only](charters/i5-maria-keyboard-only-routes-and-full-hubs.md) (this iteration's keyboard-only guest session) | Agent run in Playwright at 195 px (about 10 min), then done by the member on 19 December (31 min, AI-assisted notes): RIA-3880 (medium), RIA-3881, RIA-3882, RIA-3883 (low), four questions |
| Martim | [A whole stay on staging](charters/i5-martim-a-whole-stay-on-staging.md) | Done on 20 December (about 15 min, AI-assisted via Playwright MCP): [RIA-4129](https://riaride.atlassian.net/browse/RIA-4129) (high demo risk, mitigated only), [RIA-4130](https://riaride.atlassian.net/browse/RIA-4130) (medium, mitigated only), 3 low (badge spacing, ViewTransition not confirmed fixed, duplicate header on `/grafana/login`), 2 questions |
| Tomás | [Account administration and live sessions](charters/i5-tomas-account-administration-and-roles.md) | Done by the member on 21 December (18 min, AI-assisted): RIA-4181 (high), RIA-4182, RIA-4183 (medium), RIA-4184, RIA-4185, RIA-4186, RIA-4187 (low), five questions |
