package com.riaride.payments;

/** How a deposit refund ended: refunded (or completing at the provider), or refused for good. */
public enum DepositRefundResult {
  REFUNDED,
  FAILED
}
