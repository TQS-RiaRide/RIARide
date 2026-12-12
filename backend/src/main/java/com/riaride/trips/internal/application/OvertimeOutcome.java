package com.riaride.trips.internal.application;

/**
 * An ended trip's overtime (RIA-88).
 *
 * @param blocks the 15-minute blocks charged
 * @param amountCents their amount, in euro cents
 * @param status where the charge stands
 */
public record OvertimeOutcome(long blocks, long amountCents, OvertimeStatus status) {}
