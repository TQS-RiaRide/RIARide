# Pairwise test models (RIA-128, RIA-1108)

PICT models for the test technique in QA Manual section 5.5 (T7). Each model generates a CSV that
feeds a JUnit parameterized test.

| Model | Cases | Test |
|---|---|---|
| `overtime.pict` | `overtime-cases.csv` | `OvertimePairwiseTest`: BR7 to BR9, the overtime of a trip, from the maximum trip duration, the grace period, the pass expiry and the trip length |
| `start-eligibility.pict` | `start-eligibility-cases.csv` | `StartTripEligibilityPairwiseTest`: BR1, BR6, BR11 and BR12, who may start a trip now, from the active stay, the usable pass, a trip in progress, the pass's booking and the bike's battery; `start-eligibility.seed` adds a rider with every booking and a battery on each side of 20 %, because the early refusals hide the rest |
| `pass-lifetime.pict` | `pass-lifetime-cases.csv` | `PassLifetimePairwiseTest`: BR1, BR2 and BR4, when a pass ends, is usable and is closed, from its type, the end of the stay, whether the first trip happened and when it is looked at |
| `vehicle-booking-policy.pict` | `vehicle-booking-policy-cases.csv` | `VehicleBookingPolicyPairwiseTest`: BR12 and BR14, booking/start outcome from vehicle type, hotel allowed-types rule, vehicle status, battery level and action |

## Regenerate

Install [PICT](https://github.com/microsoft/pict) (build with `make`) and Python 3, then, from this
directory:

```bash
./generate.sh                 # overtime
./generate-pass-lifetime.sh   # pass lifetime
./generate-start-eligibility.sh   # start eligibility
```

`generate.sh` runs PICT with pairwise (order 2) coverage and adds the expected blocks and amount of
each row. It works them out from the business rules, with its own arithmetic, so the expected
results never come from the code under test. Commit the model and the CSV together, and have the
Product Owner review the expected columns when the rules change.

PICT is deterministic for a given model, so the same model always gives the same CSV.

`pass-lifetime.seed` seeds two rows (`/e:`) that pairs alone leave out: a used three-day pass whose stay
ends after 72 h, where the type, the end of the stay and the first trip together decide the end.

## What each factor must do

Every factor of a model must be able to change the result of the code under test, or the pairs
PICT covers are not exercised. The first overtime model (RIA-128) had the pass type as a factor, but
`OvertimePolicy` only sees when the pass expires, so the pass type never reached it. RIA-1108
replaced it with the maximum trip duration (a hotel can change it, RIA-96) and the grace period.

The end of the stay was a factor too, constrained to be no earlier than the pass expiry. With that
constraint it was never the earliest limit, so it never changed a result: leaving it out of
`OvertimePolicy` kept every pairwise case passing. The constraint is not a choice of the model: a
pass never outlasts the stay (BR2, `Pass.activate`), and a stay pass expires when the stay ends. So
the end of the stay is not a factor; the test gives it the pass expiry, as for a stay pass, and
`OvertimePolicyTest` covers a stay that ends before the maximum trip duration (BR9).

## The oracle

`generate.sh` works out the expected results with its own arithmetic. It follows the same reading
of the rules as the code, so a misreading of a rule could be in both. To guard against that, the
Product Owner checks rows of the CSV by hand against the business rules, and the pull request that
changes the model lists the rows checked.
