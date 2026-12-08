package com.riaride.payments;

import java.util.Optional;
import java.util.UUID;

// Public API of the payments module for the trips module: charges a trip's overtime off-session,
// to the card saved when the pass was bought (RIA-88, ADR 0008).
public interface OvertimeCharges {

  // Once per idempotency key: a key already charged, or refused for good, is not tried again. A
  // refusal (card declined, authentication required) is recorded as FAILED and returned, and
  // DepositRefundJob takes it from the deposit (RIA-114). A TransientPaymentException is thrown
  // with nothing recorded, so the caller retries with the same key.
  OvertimeChargeResult charge(UUID passId, Money amount, String idempotencyKey);

  // Records overtime whose last charge attempt failed for now too as FAILED, so the deposit
  // fallback (RIA-114) and the operator dashboard find it. A key already recorded is left as it
  // is.
  void recordUnpaid(UUID passId, Money amount, String idempotencyKey);

  // How the charge with this key ended, for the guest's trip list (RIA-88): CHARGED, FAILED
  // (refused
  // for good or given up after the last attempt), or empty while nothing is recorded, because the
  // charge is being made or retried.
  Optional<OvertimeChargeResult> resultOf(String idempotencyKey);

  // The charge with this key as recorded, with its amount (RIA-114: the deposit is reduced by what
  // was recorded unpaid, not by what today's overtime rules would compute), or empty while nothing
  // is recorded.
  Optional<RecordedOvertime> recordedOf(String idempotencyKey);
}
