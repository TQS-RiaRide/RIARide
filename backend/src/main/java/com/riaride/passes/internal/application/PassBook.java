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
   * given pass is marked paid too.
   *
   * @param pass the reserved pass
   * @param idempotencyKey the guest-scoped idempotency key of the purchase
   * @param result the payment provider's result of the charge
   * @throws IllegalStateException if the reservation no longer exists or is no longer pending
   */
  @Transactional
  public void confirm(Pass pass, String idempotencyKey, PurchaseResult result) {
    var stored =
        passes
            .findById(pass.getId())
            .orElseThrow(() -> new IllegalStateException("No reserved pass"));
    stored.confirmPayment();
    pass.confirmPayment();
    passes.saveAndFlush(stored);
    ledger.recordPurchase(stored.getId(), idempotencyKey, stored.amountToCharge(), result);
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
