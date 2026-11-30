package com.riaride.trips.internal.application;

// An ended trip's overtime (RIA-88): the 15-minute blocks charged, their amount and the charge's
// status.
public record OvertimeOutcome(long blocks, long amountCents, OvertimeStatus status) {}
