package com.riaride.payments;

/**
 * The provider's references, kept with the pass: the payment (for refunds) and the customer and
 * saved payment method (for off-session overtime charges).
 *
 * @param paymentRef the provider's payment, refunded later
 * @param customerRef the provider's customer, for off-session charges
 * @param paymentMethodRef the saved payment method, for off-session charges
 */
public record PurchaseResult(String paymentRef, String customerRef, String paymentMethodRef) {}
