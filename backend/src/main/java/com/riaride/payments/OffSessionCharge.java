package com.riaride.payments;

/**
 * Charges the card saved at purchase while the guest is not present, for example for overtime.
 *
 * @param customerRef the provider's customer saved at purchase
 * @param paymentMethodRef the provider's payment method saved at purchase
 * @param amount the amount to charge
 * @param idempotencyKey identifies this charge, so a retry never charges twice
 */
public record OffSessionCharge(
    String customerRef, String paymentMethodRef, Money amount, String idempotencyKey) {

  /**
   * Checks that every component is given.
   *
   * @throws IllegalArgumentException if a component is {@code null} or a text is blank
   */
  public OffSessionCharge {
    Require.text(customerRef, "customerRef");
    Require.text(paymentMethodRef, "paymentMethodRef");
    Require.present(amount, "amount");
    Require.text(idempotencyKey, "idempotencyKey");
  }
}
