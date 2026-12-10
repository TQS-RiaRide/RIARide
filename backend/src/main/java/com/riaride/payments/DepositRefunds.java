package com.riaride.payments;

import java.util.Optional;
import java.util.UUID;

/**
 * Public API of the payments module for the passes module: refunds a pass's deposit to the card it
 * was bought with (RIA-114, BR5, ADR 0008).
 */
public interface DepositRefunds {

  /**
   * Refunds the amount against the pass's purchase payment, once per idempotency key.
   *
   * <p>A key already recorded is answered from the ledger. A refusal for good is recorded as {@link
   * DepositRefundResult#FAILED} and returned. The provider is called outside any database
   * transaction.
   *
   * @param passId the pass whose deposit is refunded
   * @param amount the amount to refund
   * @param idempotencyKey identifies this refund across retries
   * @return {@link DepositRefundResult#REFUNDED}, also when the provider completes it later, or
   *     {@link DepositRefundResult#FAILED}
   * @throws TransientPaymentException with nothing recorded, so the caller retries with the same
   *     key
   */
  DepositRefundResult refund(UUID passId, Money amount, String idempotencyKey);

  /**
   * Returns the result recorded with the key, without calling the provider.
   *
   * @param idempotencyKey the refund's idempotency key
   * @return the recorded result, or empty if none was recorded
   */
  Optional<DepositRefundResult> recordedResultOf(String idempotencyKey);
}
