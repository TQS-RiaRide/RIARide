# Charter: trips under contention

## Charter

| Field | Value |
|---|---|
| Mission | Explore **starting and ending trips under contention** with **two guests, the simulator and parallel requests** to discover **bikes stuck as reserved or in use** |
| Tester | Maria |
| Iteration | I3 |
| Timebox | 60 minutes |
| Jira task | [RIA-142](https://riaride.atlassian.net/browse/RIA-142) |
| Stories and business rules | RIA-54, RIA-55, RIA-90; BR6, BR10, BR11, BR13 |

**Why this area.** Bookings, trips and the bike lifecycle are state machines changed by guests, by telemetry and by scheduled jobs at the same time. A wrong interleaving leaves a bike nobody can use, and only some races have integration tests.

**Areas and risks to cover**

- Two guests booking or starting the same bike at once: one wins, the other gets a clear 409.
- One guest trying a second bike on the same pass (BR6).
- Ending a trip at a full hub, and at a hub that fills up during the request (BR10).
- An unlock the simulator never confirms (stop the simulator): the trip fails after 30 s, the pass stays inactive, the bike stays reserved until the booking expires (BR13, BR11).
- A booking that expires while its trip is starting.
- Ending the same trip twice, from two tabs.

**Out of scope.** Charges and overtime (Inês's charter); the operator screens.

**Setup**

- Build: `dev`
- Environment: local Compose stack with the simulator, `docker compose -f infra/compose.yaml --profile app --profile sim up -d --build`
- Users and data: two synthetic guests signed up with stay codes from `manager.centro`; hubs and bikes registered as `operator.rodaleve`
- Tools: two browser sessions, a REST client able to send parallel requests, `mosquitto_sub` on the telemetry topics, backend logs

## Debrief

**Run by an agent.** This session was run by Claude (`ai:assisted`) on Maria's request, through the API with a driver script, since the risks are races that a person cannot time by hand in a browser. Maria reviewed the findings. Session date: 5 December 2026, after the end of I3, so the build is `dev` at `3e74b7e2` (I4 work in progress) with the RIA-124 demo data.

| Field | Value |
|---|---|
| Session notes | [RIA-142, comment of 5 December](https://riaride.atlassian.net/browse/RIA-142?focusedCommentId=10157); details below, under *Session notes* |
| Time spent on the charter / off it / on setup | About 2 minutes per run of the driver on the charter, most of it waiting for the 30 s unlock timeout and the expiry job; the script was run twice. About 30 minutes on setup: writing the driver, the missing Keycloak client secret and the passes (see *Setup notes*) |
| Bugs | None. Every race tried ended with one winner and a clear 409 for the loser, and no bike was left reserved or in use |
| New automated tests | None. The races found no gap: `BookBikeApiIT`, `StartTripApiIT` and `EndTripApiIT` already run the parallel booking, start and end cases |
| Open questions | Starting a trip on a bike that another guest holds answers "This bike cannot be booked now", which speaks of booking while the guest is starting a trip: keep one message for both, or say "This bike is not available"? |
| Next charter | BR13's "the pass stays inactive after a failed unlock", not observed here (see below); the same races from two browser tabs, to see what the UI shows the loser |

### Setup notes

- Local Compose stack with `--profile app --profile sim` and `SPRING_PROFILES_ACTIVE=demo` (RIA-124 demo data: 8 hubs, 45 bikes).
- `infra/.env` had no `KEYCLOAK_BACKEND_CLIENT_SECRET`, so guest sign-up would fail; the driver copied it from the realm and restarted the backend. Martim's session hit the same step, so `create-dev-users.sh` could write it to `.env` itself.
- A second guest, `guest.two@example.test`, signed up through the API with the demo stay code `DMCENTR2`; `guest.demo` is the first.
- `infra/.env` had only the placeholder Stripe key, so each guest got a stay pass inserted in the database, as in Inês's and Martim's sessions.
- The driver was run twice. Both guests' passes were activated by the first run, so in the run logged here they were already `ACTIVE`.

### Results

| # | Risk in the charter | What was tried | What happened | Rule |
|---|---|---|---|---|
| 1 | Two guests book the same bike | Both `POST /reservations` for EB-101 at the same instant | One 201, one 409 *Bike not available*; one active reservation | BR11 |
| 2 | Unlock never confirmed | Simulator stopped, then `POST /trips` on the booked bike | 202 `STARTING`, `FAILED` after 33 s, within the 35 s bound (30 s timeout plus the 5 s check interval); bike stays `RESERVED` and the reservation `ACTIVE` | BR13, BR11 |
| 3 | Held bike | The other guest starts it; the holder starts another bike | 409 *Bike not available*; 409 *Reservation held for another bike* | BR11 |
| 4 | Retry after the failed unlock | Simulator back, the holder starts the held bike again | Reuses the reservation, `IN_USE` in 0.5 s | BR11, BR13 |
| 5 | Two guests start the same bike | Both `POST /trips` for EB-101 at the same instant | One 202, one 409; one trip | BR11, BR6 |
| 6 | Second bike on the same pass | Start, book, and two parallel starts of EB-102 while riding | 409 *Trip already in progress* each time | BR6 |
| 7 | End at a full hub | Both riders end at Mercado do Peixe (4 of 4) | 409 *Hub full* with the three nearest hubs and their free slots | BR10 |
| 8 | Hub fills during the request | Farol da Ria set to one free slot, both riders end there at once | One 200, one 409 *Hub full* with other hubs; the hub ends at 5 of 5 | BR10 |
| 9 | Same trip ended twice | Two parallel `POST /trips/{id}/end`, then a third at another hub | One 200, then 409 *Trip not in progress* | BR10 |
| 10 | Booking expired before its trip starts | Hold moved into the past in the database, then `POST /trips` | Old hold `EXPIRED`, a new one taken, trip started | BR11 |
| 11 | Booking expires while its trip is starting | Simulator stopped, trip `STARTING`, hold expired in the database | Trip `FAILED` after 31 s; the expiry job released the bike (`AVAILABLE`); the other guest then rode it | BR11, BR13 |

At the end no trip was in progress and no bike was reserved. Farol da Ria's capacity was set back to 6.

### Session notes

- Every race was settled in the database: no case had two winners, and every response took under 50 ms.
- The 409 messages tell the guest what to do (choose another bike, wait for the hold, end at one of the listed hubs), except the wording in the open question.
- Not observed: whether a pass stays `INACTIVE` after a failed unlock (BR13), as the passes were already active; the RIA-54 Cucumber scenario checks it (`the guest's pass is not active`).
- Signing the second guest up again with the same stay code answers 422 *Invalid stay code*, the behaviour behind the open question in Martim's session.
- Out of the charter, so not explored: what the guest UI shows the loser of a race.
