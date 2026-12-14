#!/usr/bin/env bash
# Regenerates pass-lifetime-cases.csv from pass-lifetime.pict (RIA-133). Needs PICT on the PATH
# (https://github.com/microsoft/pict) and python3. Run from this directory.
#
# The expected columns are worked out here, from BR1, BR2 and BR4, and never by the code under test:
# a used pass ends 24 h (one-day) or 72 h (three-day) after its first trip, but never after the end
# of the stay, and a stay pass ends with the stay; a pass never used ends with the stay. It can be
# used strictly before it ends, and is closed from the moment it ends.
#
# pass-lifetime.seed adds the rows pairs alone leave out: the end of a used pass is decided by three
# factors together (type, end of the stay, first trip), so a used three-day pass must be seen with a
# stay that outlasts its 72 h. Order 3 on those three factors would give the full 126 cases.
set -euo pipefail

pict pass-lifetime.pict /o:2 /e:pass-lifetime.seed | python3 -c '
import sys

DURATION_MINUTES = {"ONE_DAY": 24 * 60, "THREE_DAY": 72 * 60, "STAY": None}

rows = [line.rstrip("\n").split("\t") for line in sys.stdin][1:]
print("passType,stayEndsAfterMinutes,used,probeMinutes,expectedEndMinutes,expectedUsable,expectedClosed")
for pass_type, stay_ends, used, probe in rows:
    stay_ends, probe = int(stay_ends), int(probe)
    duration = DURATION_MINUTES[pass_type]
    end = stay_ends if used == "no" or duration is None else min(duration, stay_ends)
    at = end + probe
    print(f"{pass_type},{stay_ends},{used},{probe},{end},{str(at < end).lower()},{str(at >= end).lower()}")
' > pass-lifetime-cases.csv
