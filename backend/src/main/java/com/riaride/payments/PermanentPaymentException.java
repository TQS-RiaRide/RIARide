package com.riaride.payments;

/**
 * Thrown when the payment was refused and retrying will not change that (card declined,
 * authentication required, invalid request or configuration).
 */
public final class PermanentPaymentException extends PaymentException {

  /**
   * Creates the exception.
   *
   * @param reason the provider's error code or status, never card data or credentials
   * @param message what went wrong
   * @param paymentRef the provider's payment or refund, or {@code null} if none was created
   */
  public PermanentPaymentException(String reason, String message, String paymentRef) {
    super(reason, message, paymentRef);
  }
}
