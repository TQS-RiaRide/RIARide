package com.riaride.payments;

import java.util.UUID;

/**
 * A purchase payment already recorded for an idempotency key.
 *
 * @param passId the pass bought
 * @param paymentRef the provider's payment
 */
public record RecordedPurchase(UUID passId, String paymentRef) {}
