package com.riaride.payments;

/**
 * Thrown when the provider could not be reached, failed on its side (network error, 5xx, rate
 * limit, timeout), is still processing the payment, or is busy with the same request.
 *
 * <p>Retrying later with the same idempotency key is safe; a new key could charge twice.
 */
public final class TransientPaymentException extends PaymentException {

  /**
   * Creates the exception.
   *
   * @param reason the provider's error code or status, never card data or credentials
   * @param message what went wrong
   * @param paymentRef the provider's payment or refund, or {@code null} if none was created
   */
  public TransientPaymentException(String reason, String message, String paymentRef) {
    super(reason, message, paymentRef);
  }
}
