package com.riaride.payments;

/**
 * An overtime charge as the ledger recorded it (RIA-114).
 *
 * @param result how the charge ended
 * @param amountCents its amount in euro cents, which is what a FAILED charge left unpaid
 */
public record RecordedOvertime(OvertimeChargeResult result, long amountCents) {}
