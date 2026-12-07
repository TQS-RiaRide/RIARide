package com.riaride.payments.internal.ledger;

import com.riaride.payments.DepositRefundResult;
import com.riaride.payments.DepositRefunds;
import com.riaride.payments.Money;
import com.riaride.payments.PaymentGateway;
import com.riaride.payments.PermanentPaymentException;
import com.riaride.payments.RefundRequest;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

// Refunds a deposit against the pass's purchase (RIA-114), as OvertimeChargeService charges
// overtime: the provider is called outside any transaction, the idempotency key goes to the
// provider too, and the unique key in the ledger lets only one attempt record the refund.
@Service
class DepositRefundService implements DepositRefunds {

  private static final Logger log = LoggerFactory.getLogger(DepositRefundService.class);

  private final PaymentRepository payments;
  private final PaymentGateway gateway;

  DepositRefundService(PaymentRepository payments, PaymentGateway gateway) {
    this.payments = payments;
    this.gateway = gateway;
  }

  @Override
  public DepositRefundResult refund(UUID passId, Money amount, String idempotencyKey) {
    var recorded = payments.findByIdempotencyKey(idempotencyKey);
    if (recorded.isPresent()) {
      return resultOf(recorded.get());
    }
    var purchase =
        payments
            .findFirstByPassIdAndKind(passId, Payment.Kind.PURCHASE)
            .orElseThrow(() -> new IllegalStateException("The pass has no purchase payment"));
    try {
      // A pending refund is completed by the provider: it is recorded as made, never sent again.
      var refund =
          gateway.refund(new RefundRequest(purchase.getProviderRef(), amount, idempotencyKey));
      record(Payment.depositRefund(passId, amount.cents(), refund.refundRef(), idempotencyKey));
      return DepositRefundResult.REFUNDED;
    } catch (PermanentPaymentException refused) {
      log.error("Deposit refund for pass {} refused ({})", passId, refused.reason());
      record(Payment.failedDepositRefund(passId, amount.cents(), idempotencyKey));
      return DepositRefundResult.FAILED;
    }
  }

  @Override
  public Optional<DepositRefundResult> recordedResultOf(String idempotencyKey) {
    return payments.findByIdempotencyKey(idempotencyKey).map(DepositRefundService::resultOf);
  }

  // Another attempt with the same key recorded it first: the provider gave both the same result.
  // Any other violation (a check, the pass's foreign key) is thrown: the refund was made but not
  // recorded, and must not pass for recorded.
  private void record(Payment payment) {
    try {
      payments.save(payment);
    } catch (DataIntegrityViolationException violation) {
      if (payments.findByIdempotencyKey(payment.getIdempotencyKey()).isEmpty()) {
        throw violation;
      }
      log.info("Deposit refund {} was already recorded", payment.getIdempotencyKey());
    }
  }

  private static DepositRefundResult resultOf(Payment payment) {
    return payment.getStatus() == Payment.Status.SUCCEEDED
        ? DepositRefundResult.REFUNDED
        : DepositRefundResult.FAILED;
  }
}
