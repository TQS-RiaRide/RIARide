package com.riaride.trips.internal.application;

// Where an ended trip's overtime stands, for the guest (RIA-88): no overtime, being charged (the
// charge runs after the trip ends and is retried while the payment provider is down), charged, or
// left unpaid (refused for good, or given up after the last attempt).
public enum OvertimeStatus {
  NONE,
  PENDING,
  CHARGED,
  UNPAID
}
