package com.riaride.passes.internal.application;

import com.riaride.passes.DepositSettlement;
import com.riaride.passes.PassDeposits;
import com.riaride.passes.internal.domain.Pass;
import com.riaride.passes.internal.persistence.PassRepository;
import com.riaride.payments.DepositRefundResult;
import com.riaride.payments.DepositRefunds;
import com.riaride.payments.Money;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionOperations;

// Settles the deposit of a closed pass (RIA-114, BR5). The refund is made outside any transaction,
// with the pass's own idempotency key, so a slow provider holds no lock and a repeated run gets the
// same refund. The pass is then locked and the outcome recorded, if no other run recorded one
// first.
@Service
class DepositSettlementService implements PassDeposits {

  private final PassRepository passes;
  private final DepositRefunds refunds;
  private final TransactionOperations transactions;

  DepositSettlementService(
      PassRepository passes, DepositRefunds refunds, TransactionOperations transactions) {
    this.passes = passes;
    this.refunds = refunds;
    this.transactions = transactions;
  }

  @Override
  public List<UUID> findClosedPassesWithHeldDeposit() {
    return passes.findIdsOfClosedPassesWithHeldDeposit();
  }

  @Override
  public DepositSettlement settleDeposit(UUID passId, long unpaidOvertimeCents) {
    var pass = passes.findById(passId).orElseThrow(() -> new IllegalArgumentException("No pass"));
    if (!pass.awaitsDepositSettlement()) {
      return DepositSettlement.NOT_DUE;
    }
    var refund = pass.depositRefundAfter(unpaidOvertimeCents);
    if (refund == 0) {
      return record(passId, Pass::depositWithheld, DepositSettlement.WITHHELD);
    }
    var result = refunds.refund(passId, Money.cents(refund), "pass-" + passId + ":deposit");
    return result == DepositRefundResult.REFUNDED
        ? record(passId, locked -> locked.depositRefunded(refund), DepositSettlement.REFUNDED)
        : record(passId, Pass::depositRefundFailed, DepositSettlement.REFUND_FAILED);
  }

  private DepositSettlement record(
      UUID passId, Consumer<Pass> settle, DepositSettlement settlement) {
    return transactions.execute(status -> {
      var pass = passes.findByIdForUpdate(passId).orElseThrow();
      if (!pass.awaitsDepositSettlement()) {
        return DepositSettlement.NOT_DUE;
      }
      settle.accept(pass);
      return settlement;
    });
  }
}
