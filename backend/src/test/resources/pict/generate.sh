#!/usr/bin/env bash
# Regenerates overtime-cases.csv from overtime.pict (RIA-128). Needs PICT on the PATH
# (https://github.com/microsoft/pict) and python3. Run from this directory.
#
# The expected columns are worked out here, from BR7 to BR9, and never by the code under test:
# overtime starts at the earliest of 3 h after the trip start, the pass expiry and the end of the
# stay, and is charged per started 15-minute block at 2.00 EUR with no grace period (RIA-88).
set -euo pipefail

pict overtime.pict /o:2 | python3 -c '
import math, sys

BLOCK_SECONDS = 15 * 60
PRICE_CENTS = 200
MAX_TRIP_SECONDS = 3 * 3600

rows = [line.rstrip("\n").split("\t") for line in sys.stdin][1:]
print("passType,expiryAfterStartMinutes,stayEndAfterStartMinutes,tripSeconds,expectedBlocks,expectedCents")
for pass_type, expiry, stay_end, trip in rows:
    limit = min(MAX_TRIP_SECONDS, int(expiry) * 60, int(stay_end) * 60)
    blocks = math.ceil(max(0, int(trip) - limit) / BLOCK_SECONDS)
    print(f"{pass_type},{expiry},{stay_end},{trip},{blocks},{blocks * PRICE_CENTS}")
' > overtime-cases.csv
