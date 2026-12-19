package com.riaride.fleet.internal.application;

// Published inside the fleet module when a technician swaps a vehicle's battery (RIA-3822), so
// VehicleBatterySwapAnnouncer sends the MQTT command only after the transaction commits.
record VehicleBatterySwapped(String vehicleCode) {}
