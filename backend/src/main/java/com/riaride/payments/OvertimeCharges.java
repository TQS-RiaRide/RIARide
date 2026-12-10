package com.riaride.payments;

import java.util.Optional;
import java.util.UUID;

/**
 * Public API of the payments module for the trips module: charges a trip's overtime off-session, to
 * the card saved when the pass was bought (RIA-88, ADR 0008).
 */
public interface OvertimeCharges {

  /**
   * Charges a trip's overtime, once per idempotency key.
   *
   * <p>A key already charged, or refused for good, is not tried again. A refusal (card declined,
   * authentication required) is recorded as {@link OvertimeChargeResult#FAILED} and returned, and
   * DepositRefundJob takes it from the deposit (RIA-114).
   *
   * @param passId the pass whose saved card is charged
   * @param amount the overtime to charge
   * @param idempotencyKey identifies this charge across retries
   * @return how the charge ended
   * @throws TransientPaymentException with nothing recorded, so the caller retries with the same
   *     key
   */
  OvertimeChargeResult charge(UUID passId, Money amount, String idempotencyKey);

  /**
   * Records as {@link OvertimeChargeResult#FAILED} overtime whose last charge attempt also failed
   * for now, so the deposit fallback (RIA-114) and the operator dashboard find it.
   *
   * <p>A key already recorded is left as it is.
   *
   * @param passId the pass the overtime belongs to
   * @param amount the unpaid overtime
   * @param idempotencyKey the charge's idempotency key
   */
  void recordUnpaid(UUID passId, Money amount, String idempotencyKey);

  /**
   * Returns how the charge with this key ended, for the guest's trip list (RIA-88).
   *
   * @param idempotencyKey the charge's idempotency key
   * @return {@link OvertimeChargeResult#CHARGED}, {@link OvertimeChargeResult#FAILED} (refused for
   *     good or given up after the last attempt), or empty while nothing is recorded, because the
   *     charge is being made or retried
   */
  Optional<OvertimeChargeResult> resultOf(String idempotencyKey);

  /**
   * Returns the charge with this key as recorded, with its amount.
   *
   * <p>The deposit is reduced by what was recorded unpaid, not by what today's overtime rules would
   * compute (RIA-114).
   *
   * @param idempotencyKey the charge's idempotency key
   * @return the recorded charge, or empty while nothing is recorded
   */
  Optional<RecordedOvertime> recordedOf(String idempotencyKey);
}
