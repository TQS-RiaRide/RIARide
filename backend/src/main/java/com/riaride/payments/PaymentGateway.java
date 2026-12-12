package com.riaride.payments;

import java.util.Optional;

/**
 * Port to the payment provider (ADR 0008).
 *
 * <p>Every operation takes an idempotency key. A failure is a {@link TransientPaymentException},
 * which the caller may retry with the same key, or a {@link PermanentPaymentException}, which is
 * final. The gateway itself never retries.
 */
public interface PaymentGateway {

  /**
   * Charges a pass's price and deposit and saves the card for later off-session charges.
   *
   * @param request the amount, payment method, reference and idempotency key
   * @return the provider's references for refunds and off-session charges
   * @throws TransientPaymentException if the payment may succeed on a retry with the same key
   * @throws PermanentPaymentException if the payment was refused for good
   */
  PurchaseResult purchase(PurchaseRequest request);

  /**
   * Charges the card saved at purchase while the guest is not present.
   *
   * @param charge the saved customer and card, the amount and the idempotency key
   * @return the provider's payment reference
   * @throws TransientPaymentException if the charge may succeed on a retry with the same key
   * @throws PermanentPaymentException if the charge was refused for good
   */
  String chargeOffSession(OffSessionCharge charge);

  /**
   * Refunds all or part of a payment.
   *
   * @param request the payment, the amount and the idempotency key
   * @return the provider's refund, possibly still pending
   * @throws TransientPaymentException if the refund may succeed on a retry with the same key
   * @throws PermanentPaymentException if the refund was refused for good
   */
  RefundResult refund(RefundRequest request);

  /**
   * Finds the successful purchase that was sent with this reference (RIA-174).
   *
   * <p>Used for a purchase whose outcome was never recorded, for example because the backend
   * stopped between the charge and its record, so the caller can either keep the payment or release
   * the reservation.
   *
   * @param reference the reference the purchase was sent with, such as {@code pass-<id>}
   * @return the provider's references of the successful payment, or empty if no payment with this
   *     reference succeeded or the one that did was refunded
   * @throws TransientPaymentException if a payment with this reference is still processing, or the
   *     provider cannot answer now
   * @throws PermanentPaymentException if the provider refuses the lookup for good
   */
  Optional<PurchaseResult> findSucceededPurchase(String reference);
}
