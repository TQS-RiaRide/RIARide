package com.riaride.passes;

import java.util.List;
import java.util.UUID;

/**
 * Public API of the passes module for the trips module: the deposit at the end of a pass (RIA-114,
 * BR5).
 *
 * <p>The passes module cannot read trips, so trips says when every trip of a closed pass is
 * settled, and how much overtime was left unpaid.
 */
public interface PassDeposits {

  /** Returns the ids of the closed passes whose deposit is still held. */
  List<UUID> findClosedPassesWithHeldDeposit();

  /**
   * Refunds the deposit less the unpaid overtime, or withholds it when nothing is left.
   *
   * <p>Safe to call again: a deposit already settled, or a pass still open, is {@code NOT_DUE}. A
   * {@code TransientPaymentException} leaves the deposit held, for the next call. The payment
   * provider is called outside any transaction.
   *
   * @param passId the closed pass
   * @param unpaidOvertimeCents the overtime of the pass's trips left unpaid, in cents
   * @return how the deposit was settled
   * @throws IllegalArgumentException if no pass has the given id, or the unpaid overtime is
   *     negative
   */
  DepositSettlement settleDeposit(UUID passId, long unpaidOvertimeCents);
}
