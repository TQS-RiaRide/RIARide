package com.riaride.passes;

/**
 * How the deposit of a pass was settled (RIA-114).
 *
 * <p>Refunded (in full or less unpaid overtime), withheld, its refund refused for good, or not due
 * because the pass is still open or its deposit was already settled.
 */
public enum DepositSettlement {
  REFUNDED,
  WITHHELD,
  REFUND_FAILED,
  NOT_DUE
}
