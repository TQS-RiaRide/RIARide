#!/usr/bin/env bash
# Regenerates start-eligibility-cases.csv from start-eligibility.pict (RIA-133). Needs PICT on the
# PATH (https://github.com/microsoft/pict) and python3. Run from this directory.
#
# The expected outcome is worked out here from BR1, BR6, BR11 and BR12, never by the code under
# test. The first rule that applies wins: no active stay, no usable pass, a trip already in
# progress, a live hold on another bike. Then the bike must have at least 20 % battery, whether it
# is held for the pass or reserved afresh (an expired hold, or one whose bike is no longer reserved,
# counts as no hold); a held bike starts from its hold, any other from a new one.
#
# start-eligibility.seed adds the rows pairs alone leave out: the early refusals hide the rest, so a
# guest who may ride is seen with every hold and a battery on each side of 20 %.
set -euo pipefail

pict start-eligibility.pict /o:2 /e:start-eligibility.seed | python3 -c '
import sys

rows = [line.rstrip("\n").split("\t") for line in sys.stdin][1:]
print("activeStay,usablePass,tripInProgress,hold,battery,expectedOutcome")
for stay, usable, trip, hold, battery in rows:
    if stay == "no":
        outcome = "NO_ACTIVE_STAY"
    elif usable == "no":
        outcome = "NO_USABLE_PASS"
    elif trip == "yes":
        outcome = "TRIP_IN_PROGRESS"
    elif hold == "OTHER_LIVE":
        outcome = "HELD_FOR_ANOTHER_BIKE"
    elif int(battery) < 20:
        outcome = "BATTERY_TOO_LOW"
    elif hold == "OWN_LIVE":
        outcome = "STARTED_FROM_HOLD"
    else:
        outcome = "STARTED_WITH_NEW_HOLD"
    print(f"{stay},{usable},{trip},{hold},{battery},{outcome}")
' > start-eligibility-cases.csv
