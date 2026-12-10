package com.riaride.payments;

/**
 * Refunds all or part of a payment, for example the deposit at the end of a pass.
 *
 * @param paymentRef the provider's payment to refund
 * @param amount the amount to refund
 * @param idempotencyKey identifies this refund, so a retry never refunds twice
 */
public record RefundRequest(String paymentRef, Money amount, String idempotencyKey) {

  /**
   * Checks that every component is given.
   *
   * @throws IllegalArgumentException if a component is {@code null} or a text is blank
   */
  public RefundRequest {
    Require.text(paymentRef, "paymentRef");
    Require.present(amount, "amount");
    Require.text(idempotencyKey, "idempotencyKey");
  }
}
