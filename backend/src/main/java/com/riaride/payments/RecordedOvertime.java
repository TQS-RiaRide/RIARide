package com.riaride.payments;

// An overtime charge as the ledger recorded it (RIA-114): how it ended, and its amount in cents,
// which is what a FAILED charge left unpaid.
public record RecordedOvertime(OvertimeChargeResult result, long amountCents) {}
