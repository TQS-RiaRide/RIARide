package com.riaride.passes.internal.application;

import com.riaride.passes.internal.domain.PassType;

/**
 * A guest's request to buy a pass.
 *
 * @param keycloakId identifies the guest from their token
 * @param passType the type of pass to buy
 * @param paymentMethod the payment provider's payment method to charge
 * @param idempotencyKey identifies this purchase, so a retry never charges twice
 * @param expectedTotalCents the price and deposit the guest was shown, in cents, or {@code null}
 *     when the client does not send it; a first attempt is refused if the price has changed since
 *     (review of #128)
 */
public record PurchasePassCommand(
    String keycloakId,
    PassType passType,
    String paymentMethod,
    String idempotencyKey,
    Long expectedTotalCents) {}
