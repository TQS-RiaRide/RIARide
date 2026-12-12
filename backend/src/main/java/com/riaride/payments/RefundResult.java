package com.riaride.payments;

/**
 * A refund the provider accepted.
 *
 * @param refundRef the provider's refund
 * @param pending whether it has not reached the card yet; the provider completes it later, so the
 *     caller must not refund again
 */
public record RefundResult(String refundRef, boolean pending) {}
