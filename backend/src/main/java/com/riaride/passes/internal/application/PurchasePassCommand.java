package com.riaride.passes.internal.application;

import com.riaride.passes.internal.domain.PassType;

// keycloakId identifies the guest from their token; idempotencyKey identifies this purchase.
// expectedTotalCents is the price and deposit the guest was shown, when the client sends it: a
// first attempt is refused if the price has changed since (review of #128).
public record PurchasePassCommand(
    String keycloakId,
    PassType passType,
    String paymentMethod,
    String idempotencyKey,
    Long expectedTotalCents) {}
