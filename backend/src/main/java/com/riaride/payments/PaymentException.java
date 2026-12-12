package com.riaride.payments;

import java.util.Optional;

/**
 * A payment that did not go through.
 *
 * <p>The reason is the provider's error code or status when it gives one (for example card_declined
 * or processing), never card data or credentials. The payment reference is the provider's payment
 * or refund, when one was created, so the caller can follow it up. The provider's own exception is
 * not kept as the cause: its message can repeat the API key.
 */
public abstract sealed class PaymentException extends RuntimeException
    permits TransientPaymentException, PermanentPaymentException {

  private final String reason;
  private final String paymentRef;

  /**
   * Creates the exception.
   *
   * @param reason the provider's error code or status, never card data or credentials
   * @param message what went wrong
   * @param paymentRef the provider's payment or refund, or {@code null} if none was created
   */
  protected PaymentException(String reason, String message, String paymentRef) {
    super(message);
    this.reason = reason;
    this.paymentRef = paymentRef;
  }

  /** Returns the provider's error code or status, such as card_declined. */
  public String reason() {
    return reason;
  }

  /** Returns the provider's payment or refund, if one was created. */
  public Optional<String> paymentRef() {
    return Optional.ofNullable(paymentRef);
  }
}
