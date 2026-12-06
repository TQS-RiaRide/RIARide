# Pairwise test models (RIA-128)

PICT models for the test technique in QA Manual section 5.5 (T7). Each model generates a CSV that
feeds a JUnit parameterized test.

| Model | Cases | Test |
|---|---|---|
| `overtime.pict` | `overtime-cases.csv` | `OvertimePairwiseTest`: BR7 to BR9, the overtime of a trip |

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
