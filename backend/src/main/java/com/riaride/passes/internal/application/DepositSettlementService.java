package com.riaride.passes.internal.application;

import com.riaride.passes.DepositSettlement;
import com.riaride.passes.PassDeposits;
import com.riaride.passes.internal.domain.Pass;
import com.riaride.passes.internal.persistence.PassRepository;
import com.riaride.payments.DepositRefundResult;
import com.riaride.payments.DepositRefunds;
import com.riaride.payments.Money;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionOperations;

// Settles the deposit of a closed pass (RIA-114, BR5). The refund is made outside any transaction,
// with the pass's own idempotency key, so a slow provider holds no lock and a repeated run gets the
// same refund. The pass is then locked and the outcome recorded, if no other run recorded one
// first.
//
// Stripe honours an idempotency key for about 24 hours: a retry after that could refund twice. So
// the time of the first request is kept, and 12 hours after it the provider is no longer called.
// The ledger still answers for a refund it recorded; otherwise the refund is marked REFUND_FAILED
// for manual follow-up.
@Service
class DepositSettlementService implements PassDeposits {

  private final PassRepository passes;
  private final DepositRefunds refunds;
  static final Duration RETRY_WINDOW = Duration.ofHours(12);

  private final TransactionOperations transactions;
  private final Clock clock;

  DepositSettlementService(
      PassRepository passes,
      DepositRefunds refunds,
      TransactionOperations transactions,
      Clock clock) {
    this.passes = passes;
    this.refunds = refunds;
    this.transactions = transactions;
    this.clock = clock;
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
    var key = "pass-" + passId + ":deposit";
    var firstRequest = pass.getDepositRefundRequestedAt();
    DepositRefundResult result;
    if (firstRequest == null) {
      if (!firstRequested(passId)) {
        return DepositSettlement.NOT_DUE;
      }
      result = refunds.refund(passId, Money.cents(refund), key);
    } else if (isWithinRetryWindow(firstRequest)) {
      result = refunds.refund(passId, Money.cents(refund), key);
    } else {
      result = refunds.recordedResultOf(key).orElse(DepositRefundResult.FAILED);
    }
    return result == DepositRefundResult.REFUNDED
        ? record(passId, locked -> locked.depositRefunded(refund), DepositSettlement.REFUNDED)
        : record(passId, Pass::depositRefundFailed, DepositSettlement.REFUND_FAILED);
  }

  // The technician blamed the guest for damage (RIA-114): the deposit is withheld when settled. It
  // runs in the close's transaction, so the close and the withholding stand or fall together.
  void recordDamage(UUID passId) {
    transactions.executeWithoutResult(status ->
        passes
            .findByIdForUpdate(passId)
            .orElseThrow(() -> new IllegalArgumentException("No pass"))
            .damageAttributed());
  }

  // Kept in its own transaction before the provider is called, so a failed call still counts.
  private boolean firstRequested(UUID passId) {
    return Boolean.TRUE.equals(
        transactions.execute(status -> {
          var pass = passes.findByIdForUpdate(passId).orElseThrow();
          if (!pass.awaitsDepositSettlement()) {
            return false;
          }
          pass.depositRefundRequested(Instant.now(clock));
          return true;
        }));
  }

  // Boundary: a retry exactly 12 hours after the first request is still made.
  private boolean isWithinRetryWindow(Instant firstRequest) {
    return !Instant.now(clock).isAfter(firstRequest.plus(RETRY_WINDOW));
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
