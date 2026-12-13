package com.riaride.passes.internal.application;

import com.riaride.accounts.GuestDirectory;
import com.riaride.passes.internal.domain.Pass;
import com.riaride.passes.internal.domain.PassQuote;
import com.riaride.passes.internal.domain.PassStatus;
import com.riaride.passes.internal.persistence.PassQuoteRepository;
import com.riaride.passes.internal.persistence.PassRepository;
import com.riaride.payments.PaymentLedger;
import com.riaride.payments.PurchaseResult;
import java.time.Clock;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * The database side of a purchase, each step in its own transaction.
 *
 * <p>It reserves the pending pass before the charge, then confirms it with its payment, or releases
 * it if the payment failed.
 */
@Component
public class PassBook {

  // The payment key of a purchase confirmed by the reconciliation (RIA-174), followed by the pass
  // id: one per pass, so it never clashes with a guest's purchase key.
  static final String RECONCILED_KEY = "reconciled:";

  private final PassRepository passes;
  private final PassQuoteRepository quotes;
  private final PaymentLedger ledger;

  private final GuestDirectory guests;
  private final Clock clock;

  /** Creates the book with its repositories, the payment ledger, the guests and the clock. */
  public PassBook(
      PassRepository passes,
      PassQuoteRepository quotes,
      PaymentLedger ledger,
      GuestDirectory guests,
      Clock clock) {
    this.passes = passes;
    this.quotes = quotes;
    this.ledger = ledger;
    this.guests = guests;
    this.clock = clock;
  }

  /**
   * Stores the pending pass and, for a new purchase key, its quote.
   *
   * <p>The one-open-pass index (uq_pass_open_per_guest) refuses a concurrent purchase here, before
   * its card is charged. A new key's quote is stored with the reservation, and stays when the
   * reservation is released, so a retry with the key charges the same amounts.
   *
   * <p>The stay is read again and held until the pass is stored, so a check-out or cancellation
   * made meanwhile is never missed (RIA-1147).
   *
   * @throws NoActiveStayException if the stay has ended or was cancelled
   * @throws org.springframework.dao.DataIntegrityViolationException if the database refuses the
   *     reservation, for example because the guest already holds an open pass
   */
  @Transactional
  public void reserve(Pass pass, PassQuote quote) {
    var checkOut = guests.holdCheckOut(pass.getGuestId()).orElseThrow(NoActiveStayException::new);
    pass.endStayNoLaterThan(StayEnd.of(checkOut, clock.getZone()));
    if (quote.isNew()) {
      quotes.saveAndFlush(quote);
    }
    passes.saveAndFlush(pass);
  }

  /**
   * Marks the reserved pass paid and records its payment in the same transaction.
   *
   * <p>There is thus never a paid pass without its payment, or a payment without its pass. The
   * given pass is marked paid too. The pass row is locked, so the reconciliation job (RIA-174) and
   * this purchase never both confirm it. If it is already paid, by the job or by a concurrent
   * request with the same key, the charge of this request was that same payment (the provider
   * replays a charge for its idempotency key): the pass is returned as it is, and no second payment
   * is recorded.
   *
   * @param pass the reserved pass
   * @param idempotencyKey the guest-scoped idempotency key of the purchase
   * @param result the payment provider's result of the charge
   * @return the pass, if it was already paid; empty if this call confirmed it
   * @throws IllegalStateException if the reservation no longer exists
   */
  @Transactional
  public Optional<Pass> confirm(Pass pass, String idempotencyKey, PurchaseResult result) {
    var stored =
        passes
            .findByIdForUpdate(pass.getId())
            .orElseThrow(() -> new IllegalStateException("No reserved pass"));
    if (stored.getStatus() != PassStatus.PENDING) {
      return Optional.of(stored);
    }
    stored.confirmPayment();
    pass.confirmPayment();
    passes.saveAndFlush(stored);
    ledger.recordPurchase(stored.getId(), idempotencyKey, stored.amountToCharge(), result);
    return Optional.empty();
  }

  /**
   * Confirms a purchase left pending whose payment the provider shows as succeeded (RIA-174).
   *
   * <p>The pass is locked and confirmed only while it is still PENDING, and its payment is recorded
   * in the same transaction, under a key of its own: the guest's purchase key is not stored.
   *
   * @param passId the pending pass
   * @param result the provider's references of the successful payment
   * @return whether the pass was still pending and is now paid
   */
  @Transactional
  public boolean confirmLeftPending(UUID passId, PurchaseResult result) {
    var pending =
        passes.findByIdForUpdate(passId).filter(pass -> pass.getStatus() == PassStatus.PENDING);
    if (pending.isEmpty()) {
      return false;
    }
    var pass = pending.get();
    pass.confirmPayment();
    passes.saveAndFlush(pass);
    ledger.recordPurchase(
        pass.getId(), RECONCILED_KEY + pass.getId(), pass.amountToCharge(), result);
    return true;
  }

  /**
   * Releases a purchase left pending with no successful payment (RIA-174), only while it is still
   * PENDING, so the guest can buy a pass again.
   *
   * @param passId the pending pass
   * @return whether the reservation was released
   */
  @Transactional
  public boolean releaseLeftPending(UUID passId) {
    return passes.deleteByIdAndStatus(passId, PassStatus.PENDING) > 0;
  }

  /**
   * Deletes the reservation only while it is still PENDING.
   *
   * <p>It never deletes a pass that a concurrent request with the same key has already confirmed.
   */
  @Transactional
  public void releasePending(Pass pass) {
    passes.deleteByIdAndStatus(pass.getId(), PassStatus.PENDING);
  }
}
