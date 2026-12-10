package com.riaride.passes.internal.domain;

/**
 * The state of a pass's deposit (BR5).
 *
 * <p>The deposit is held from the purchase until it is settled at the end of the pass (RIA-114):
 * refunded, less any overtime left unpaid; withheld when that overtime takes all of it; or marked
 * for manual follow-up when the payment provider refuses the refund for good.
 */
public enum DepositStatus {
  HELD,
  REFUNDED,
  WITHHELD,
  REFUND_FAILED
}
