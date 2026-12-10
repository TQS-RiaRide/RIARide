package com.riaride.payments;

import java.util.Optional;
import java.util.UUID;

/**
 * Public API of the payments module: the record of every charge, keyed by its idempotency key, so a
 * retried operation is recognised and never charged twice (architecture, "No duplicate charge").
 */
public interface PaymentLedger {

  /**
   * Returns the purchase recorded with the key.
   *
   * @param idempotencyKey the purchase's idempotency key
   * @return the recorded purchase, or empty if the key records none, or records another kind of
   *     payment
   */
  Optional<RecordedPurchase> findPurchase(String idempotencyKey);

  /**
   * Records a successful purchase of a pass, with the provider references needed later for the
   * deposit refund and off-session overtime charges. Joins the caller's transaction.
   *
   * @param passId the pass bought
   * @param idempotencyKey the purchase's idempotency key
   * @param amount the amount charged
   * @param result the provider's references
   */
  void recordPurchase(UUID passId, String idempotencyKey, Money amount, PurchaseResult result);
}
