package com.riaride.passes.internal.application;

import com.riaride.accounts.GuestDirectory;
import com.riaride.passes.internal.domain.Pass;
import com.riaride.passes.internal.domain.PassPrice;
import com.riaride.passes.internal.domain.PassQuote;
import com.riaride.passes.internal.domain.PassStatus;
import com.riaride.passes.internal.persistence.PassPriceRepository;
import com.riaride.passes.internal.persistence.PassQuoteRepository;
import com.riaride.passes.internal.persistence.PassRepository;
import com.riaride.payments.PaymentException;
import com.riaride.payments.PaymentGateway;
import com.riaride.payments.PaymentLedger;
import com.riaride.payments.PurchaseRequest;
import com.riaride.payments.PurchaseResult;
import com.riaride.payments.RefundRequest;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

/**
 * Buys a pass for a guest with an active stay (BR1): charges its base price and deposit once (BR3,
 * BR5) and stores it as inactive until the first trip (BR4).
 *
 * <p>No charge is ever left without a pass:
 *
 * <ul>
 *   <li>the pass is reserved (PENDING) before the charge, so the one-open-pass index refuses a
 *       concurrent purchase before its card is charged;
 *   <li>a failed payment releases the reservation;
 *   <li>if the pass cannot be stored after the charge, the charge is refunded.
 * </ul>
 *
 * <p>The idempotency key is scoped by guest, and the pass id is derived from it, so a retry with
 * the same key sends the provider the same parameters and gets its cached result, and a recorded
 * purchase is returned instead of charging again. The amounts are the same too: the first use of a
 * key stores its quote, and a retry charges the quote (or the pending pass), not the current price,
 * so a price change between the two never makes the provider refuse the key (review of #128).
 */
@Service
public class PurchasePassService {

  private static final Logger log = LoggerFactory.getLogger(PurchasePassService.class);

  private final GuestDirectory guests;
  private final PassPriceRepository prices;
  private final PassQuoteRepository quotes;
  private final PassRepository passes;
  private final PaymentGateway gateway;
  private final PaymentLedger ledger;
  private final PassBook book;
  private final Clock clock;

  /** Creates the service with its repositories, the payment gateway and ledger, and the clock. */
  public PurchasePassService(
      GuestDirectory guests,
      PassPriceRepository prices,
      PassQuoteRepository quotes,
      PassRepository passes,
      PaymentGateway gateway,
      PaymentLedger ledger,
      PassBook book,
      Clock clock) {
    this.guests = guests;
    this.prices = prices;
    this.quotes = quotes;
    this.passes = passes;
    this.gateway = gateway;
    this.ledger = ledger;
    this.book = book;
    this.clock = clock;
  }

  /**
   * Buys a pass, or returns the pass that an earlier purchase with the same idempotency key bought.
   *
   * <p>The pass lasts no later than the end of the guest's check-out day in Vila Ria (RIA-87).
   *
   * @return the paid pass, inactive until its first trip
   * @throws NoActiveStayException if the user is not a guest with an active stay
   * @throws IdempotencyKeyReusedException if the key was already used for another pass type
   * @throws PassPriceNotSetException if the pass type has no base price
   * @throws PassPriceChangedException if the guest was shown a total that is no longer the price
   * @throws PassAlreadyOpenException if the guest already holds an open pass
   * @throws PaymentException if the payment fails; a reservation made by this call is released
   * @throws PassNotCreatedException if the pass could not be stored after the charge, which is then
   *     refunded
   */
  public Pass purchase(PurchasePassCommand command) {
    var guestId = guests.findGuestId(command.keycloakId()).orElseThrow(NoActiveStayException::new);
    var key = guestId + ":" + command.idempotencyKey();
    var recorded = ledger.findPurchase(key);
    if (recorded.isPresent()) {
      var pass =
          passes
              .findById(recorded.get().passId())
              .orElseThrow(() -> new IllegalStateException("A recorded purchase has no pass"));
      if (pass.getPassType() != command.passType()) {
        throw new IdempotencyKeyReusedException();
      }
      return pass;
    }
    var guest =
        guests.findActiveGuest(command.keycloakId()).orElseThrow(NoActiveStayException::new);
    var pending =
        passes
            .findById(Pass.idFor(key))
            .filter(existing -> existing.getStatus() == PassStatus.PENDING);
    if (pending.isPresent() && pending.get().getPassType() != command.passType()) {
      throw new IdempotencyKeyReusedException();
    }
    // Only the request that created the reservation may release it: a retry that arrives while
    // the first request is still running (or after it died) finds the reservation, leaves it
    // alone, and charges the amounts stored on it.
    var reservedHere = pending.isEmpty();
    var pass =
        pending.orElseGet(() -> reserveNew(guestId, key, command, endOfStay(guest.checkOut())));
    var paid = charge(pass, command, key, reservedHere);
    Optional<Pass> paidBefore;
    try {
      paidBefore = book.confirm(pass, key, paid);
    } catch (RuntimeException failure) {
      // A concurrent request with the same key may have confirmed this very purchase first:
      // then it is a duplicate, not a failure, and the charge must not be refunded.
      var confirmedConcurrently =
          ledger.findPurchase(key).flatMap(purchase -> passes.findById(purchase.passId()));
      if (confirmedConcurrently.isPresent()) {
        return confirmedConcurrently.get();
      }
      var notCreated = new PassNotCreatedException(failure);
      refund(pass, paid, key, notCreated, reservedHere);
      throw notCreated;
    }
    // Already paid while this request was charging, by the reconciliation job (RIA-174) or a
    // concurrent request with the same key: the same payment, so it is kept, not refunded.
    return paidBefore.orElse(pass);
  }

  // The stay ends at the end of its check-out day in Vila Ria (Product Owner decision, RIA-87).
  private Instant endOfStay(LocalDate checkOut) {
    return checkOut.plusDays(1).atStartOfDay(clock.getZone()).toInstant();
  }

  private Pass reserveNew(
      UUID guestId, String key, PurchasePassCommand command, Instant stayEndsAt) {
    var quoted = quotedBefore(key, command);
    var price = quoted.map(PassQuote::price).orElseGet(() -> currentPrice(command));
    var pass = Pass.purchase(guestId, price, key, stayEndsAt);
    reserve(pass, quoted.orElseGet(() -> PassQuote.of(pass, clock.instant())), guestId);
    return pass;
  }

  // A key used before keeps the amounts it was quoted, whatever the price is now, so a retry sends
  // the provider the same amount with the same key (review of #128).
  private Optional<PassQuote> quotedBefore(String key, PurchasePassCommand command) {
    var quoted = quotes.findById(Pass.idFor(key));
    if (quoted.isPresent() && quoted.get().getPassType() != command.passType()) {
      throw new IdempotencyKeyReusedException();
    }
    return quoted;
  }

  // A new key is quoted the current price, and refused if the guest was shown another total.
  private PassPrice currentPrice(PurchasePassCommand command) {
    var price = prices.findById(command.passType()).orElseThrow(PassPriceNotSetException::new);
    var total = (long) price.getPriceCents() + price.getDepositCents();
    var shown = command.expectedTotalCents();
    if (shown != null && shown != total) {
      throw new PassPriceChangedException();
    }
    return price;
  }

  private void reserve(Pass pass, PassQuote quote, UUID guestId) {
    if (passes.existsByGuestIdAndStatusIn(guestId, PassStatus.OPEN)) {
      throw new PassAlreadyOpenException();
    }
    try {
      book.reserve(pass, quote);
    } catch (DataIntegrityViolationException concurrentPurchase) {
      throw new PassAlreadyOpenException();
    }
  }

  private PurchaseResult charge(
      Pass pass, PurchasePassCommand command, String key, boolean reservedHere) {
    try {
      return gateway.purchase(
          new PurchaseRequest(
              pass.amountToCharge(),
              command.paymentMethod(),
              Pass.providerReference(pass.getId()),
              key));
    } catch (PaymentException failure) {
      if (reservedHere) {
        book.releasePending(pass);
      }
      throw failure;
    }
  }

  private void refund(
      Pass pass, PurchaseResult paid, String key, RuntimeException failure, boolean reservedHere) {
    log.error(
        "Pass {} could not be stored after payment {}; refunding it",
        pass.getId(),
        paid.paymentRef());
    try {
      gateway.refund(new RefundRequest(paid.paymentRef(), pass.amountToCharge(), key + ":refund"));
    } catch (RuntimeException refundFailure) {
      failure.addSuppressed(refundFailure);
      log.error("Refund of payment {} failed; refund it by hand", paid.paymentRef());
    }
    if (!reservedHere) {
      return;
    }
    try {
      book.releasePending(pass);
    } catch (RuntimeException releaseFailure) {
      failure.addSuppressed(releaseFailure);
    }
  }
}
