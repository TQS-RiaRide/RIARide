# Pairwise test models (RIA-128, RIA-1108)

PICT models for the test technique in QA Manual section 5.5 (T7). Each model generates a CSV that
feeds a JUnit parameterized test.

| Model | Cases | Test |
|---|---|---|
| `overtime.pict` | `overtime-cases.csv` | `OvertimePairwiseTest`: BR7 to BR9, the overtime of a trip, from the maximum trip duration, the grace period, the pass expiry, the end of the stay and the trip length |

## Regenerate

Install [PICT](https://github.com/microsoft/pict) (build with `make`) and Python 3, then, from this
directory:

```bash
./generate.sh
```

`generate.sh` runs PICT with pairwise (order 2) coverage and adds the expected blocks and amount of
each row. It works them out from the business rules, with its own arithmetic, so the expected
results never come from the code under test. Commit the model and the CSV together, and have the
Product Owner review the expected columns when the rules change.

PICT is deterministic for a given model, so the same model always gives the same CSV.

## What each factor must do

Every factor of a model must be an input of the code under test, or the pairs PICT covers are not
exercised. The first overtime model (RIA-128) had the pass type as a factor, but `OvertimePolicy`
only sees when the pass expires, so the pass type never reached it. RIA-1108 replaced it with the
maximum trip duration (a hotel can change it, RIA-96) and the grace period. The pass type now
appears only through the constraint that a pass never outlasts the stay (BR2).

## The oracle

`generate.sh` works out the expected results with its own arithmetic. It follows the same reading
of the rules as the code, so a misreading of a rule could be in both. To guard against that, the
Product Owner checks rows of the CSV by hand against the business rules, and the pull request that
changes the model lists the rows checked.
