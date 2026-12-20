# book-and-start.js on the local stack, 12 December

Local runs of [`load/book-and-start.js`](../book-and-start.js) during its development (RIA-126), on the Compose stack with the `app` and `sim` profiles, k6 on the same machine (`--network host`), the loadtest data seeded before each run. They show that the script, the seed and the token refresh work for a whole run; they are not the SLO evidence, which comes from runs against staging (QA Manual 5.4).

| Run | Backend | Script | Requests failed (`flow:trip`) | p95 book | p95 start | Checks | Result |
|---|---|---|---|---|---|---|---|
| `smoke` | `feat/RIA-123` | first version | 0 of 35 | 172 ms | 40 ms | 28 of 28 | Passed |
| `load` | `feat/RIA-123` | first version | 0 of 15 502 | 21.0 ms | 11.8 ms | 12 400 of 12 400 | Passed |
| `peak` | `feat/RIA-123` | first version | 0 | 19.9 ms | 13.0 ms | 9 680 of 9 680 | Passed |
| `smoke` | `feat/RIA-123` | after the review (resumes broken cycles, no simulator faults) | 0 | 102 ms | 26.7 ms | 32 of 32 | Passed |
| `load` | `dev` at `39bd7aef` | after the review | 0 of 15 382 (0.00 %) | 18.2 ms | 12.7 ms | 11 888 of 12 161 (**97.75 %**) | SLO1 and SLO2 met |

In the last `load` run, 273 of 3 245 bookings were refused with a 4xx answer, so those cycles did not book, start and end a trip. The script did not record the reason then (it now logs it). A 2-minute run at 20 virtual users on the same backend refused none, so the cause is not known. One candidate is RIA-1134, new in that `dev`: a bike is not bookable while its last reading says it is unlocked, and a virtual user books again 2 to 5 s after ending its trip. The check rate was then a threshold of the script (above 99 %); it is now only reported (QA Manual 5.4).

Also checked by hand: with the simulator paused for 45 s during a smoke run, one unlock was not confirmed (BR13) and the next cycles resumed on the booking still held (13 of 14 checks).
