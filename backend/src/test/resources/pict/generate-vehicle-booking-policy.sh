#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"

python3 - <<'EOF'
import csv

def expected_outcome(vehicle_type, hotel_rule, status, battery_pct):
    allowed = (
        hotel_rule == "BOTH"
        or (hotel_rule == "E_BIKE_ONLY" and vehicle_type == "E_BIKE")
        or (hotel_rule == "E_SCOOTER_ONLY" and vehicle_type == "E_SCOOTER")
    )
    if not allowed:
        return "VEHICLE_TYPE_NOT_ALLOWED"
    if status == "AVAILABLE" and int(battery_pct) < 20:
        return "BATTERY_TOO_LOW"
    if status != "AVAILABLE":
        return "NOT_AVAILABLE"
    return "ALLOWED"

if __name__ == "__main__":
    import shutil, subprocess
    if shutil.which("pict"):
        out = subprocess.check_output(["pict", "vehicle-booking-policy.pict"], text=True)
        rows = [line.split("\t") for line in out.strip().splitlines()[1:]]
    else:
        raise SystemExit("pict binary not found on PATH")
    with open("vehicle-booking-policy-cases.csv", "w", newline="") as f:
        w = csv.writer(f)
        w.writerow(["VehicleType", "HotelRule", "VehicleStatus", "BatteryPct", "Action", "ExpectedOutcome"])
        for row in rows:
            vtype, rule, status, battery, action = row
            w.writerow([vtype, rule, status, battery, action, expected_outcome(vtype, rule, status, battery)])
EOF
