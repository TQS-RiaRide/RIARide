#!/usr/bin/env bash
# Regenerates overtime-cases.csv from overtime.pict (RIA-128, RIA-1108). Needs PICT on the PATH
# (https://github.com/microsoft/pict) and python3. Run from this directory.
#
# The expected columns are worked out here, from BR7 to BR9, and never by the code under test:
# overtime starts at the earliest of the maximum trip duration after the start, the pass expiry and
# the end of the stay, plus the grace period, and is charged per started 15-minute block at 2.00 EUR
# (RIA-88).
set -euo pipefail

pict overtime.pict /o:2 | python3 -c '
import math, sys

BLOCK_SECONDS = 15 * 60
PRICE_CENTS = 200

rows = [line.rstrip("\n").split("\t") for line in sys.stdin][1:]
print("maxTripMinutes,graceMinutes,expiryAfterStartMinutes,stayEndAfterStartMinutes,tripSeconds,expectedBlocks,expectedCents")
for max_trip, grace, expiry, stay_end, trip in rows:
    starts = min(int(max_trip), int(expiry), int(stay_end)) * 60 + int(grace) * 60
    blocks = math.ceil(max(0, int(trip) - starts) / BLOCK_SECONDS)
    print(f"{max_trip},{grace},{expiry},{stay_end},{trip},{blocks},{blocks * PRICE_CENTS}")
' > overtime-cases.csv
