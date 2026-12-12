package com.riaride.passes.internal.web;

import com.riaride.passes.internal.domain.PassPrice;
import com.riaride.passes.internal.domain.PassType;
import com.riaride.payments.Money;
import java.util.Locale;

// The base price and deposit of a pass type, the same at every hotel of the group (BR3).
record PassPriceResponse(PassType passType, int priceCents, int depositCents, String currency) {

  static PassPriceResponse from(PassPrice price) {
    return new PassPriceResponse(
        price.getPassType(),
        price.getPriceCents(),
        price.getDepositCents(),
        Money.CURRENCY.toUpperCase(Locale.ROOT));
  }
}
