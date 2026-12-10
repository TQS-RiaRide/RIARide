package com.riaride.payments;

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
}
