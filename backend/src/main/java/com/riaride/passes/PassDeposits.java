package com.riaride.passes;

import java.util.List;
import java.util.UUID;

// Public API of the passes module for the trips module: the deposit at the end of a pass (RIA-114,
// BR5). passes cannot read trips, so trips says when every trip of a closed pass is settled, and
// how much overtime was left unpaid.
public interface PassDeposits {

  // The closed passes whose deposit is still held.
  List<UUID> findClosedPassesWithHeldDeposit();

  // Refunds the deposit less the unpaid overtime, or withholds it when nothing is left. Safe to
  // call
  // again: a deposit already settled, or a pass still open, is NOT_DUE. A
  // TransientPaymentException leaves the deposit held, for the next call. The payment provider is
  // called outside any transaction.
  DepositSettlement settleDeposit(UUID passId, long unpaidOvertimeCents);
}
