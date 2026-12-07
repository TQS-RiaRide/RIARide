package com.riaride.payments;

import java.util.Optional;
import java.util.UUID;

// Public API of the payments module for the passes module: refunds a pass's deposit to the card it
// was bought with (RIA-114, BR5, ADR 0008).
public interface DepositRefunds {

  // Refunds the amount against the pass's purchase payment, once per idempotency key: a key already
  // recorded is answered from the ledger. A refusal for good is recorded as FAILED and returned. A
  // TransientPaymentException is thrown with nothing recorded, so the caller retries with the same
  // key. The provider is called outside any database transaction.
  DepositRefundResult refund(UUID passId, Money amount, String idempotencyKey);

  // The result recorded with the key, without calling the provider; empty if none was recorded.
  Optional<DepositRefundResult> recordedResultOf(String idempotencyKey);
}
