package com.riaride.passes.internal.web;

import jakarta.validation.constraints.NotNull;

// Its limits are checked by the domain (PassPrice), so the API and the domain give the same reason.
record PassPriceRequest(@NotNull(message = "The price is required.") Integer priceCents) {}
