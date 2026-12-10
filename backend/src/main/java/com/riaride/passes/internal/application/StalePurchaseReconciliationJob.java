package com.riaride.passes.internal.application;

import com.riaride.passes.internal.domain.Pass;
import com.riaride.passes.internal.persistence.PassRepository;
import com.riaride.payments.PaymentGateway;
import com.riaride.payments.TransientPaymentException;
import java.time.Duration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Settles the pass purchases left pending (RIA-174).
 *
 * <p>A purchase reserves its pass as PENDING before the card is charged, then confirms or releases
 * it (PurchasePassService). If the backend stops in between, the reservation stays: the guest's one
 * open pass is then a pass they cannot use, so they cannot buy another, and the card may have been
 * charged with no pass to show for it. A purchase pending for longer than {@code
 * riaride.passes.pending-purchase-timeout} is asked about at the payment provider, by the reference
 * it was sent with:
 *
 * <ul>
 *   <li>a successful payment confirms the pass and records the payment, so the guest keeps what
 *       they paid for;
 *   <li>no successful payment releases the reservation, so the guest can buy a pass again;
 *   <li>a payment still processing, or a provider that cannot answer, leaves the pass for the next
 *       run. Nothing is released on a doubt, since that could leave a charge with no pass.
 * </ul>
 *
 * <p>The timeout is far longer than a purchase request can take (the Stripe client's time-outs are
 * seconds), so no purchase still running is settled here. Each pass is settled in a transaction of
 * its own (PassBook), under the pass row lock, and only while it is still PENDING.
 */
@Component
public class StalePurchaseReconciliationJob {

  private static final Logger log = LoggerFactory.getLogger(StalePurchaseReconciliationJob.class);

  private final PassRepository passes;
  private final PaymentGateway gateway;
  private final PassBook book;
  private final Duration timeout;

  @Autowired
  StalePurchaseReconciliationJob(
      PassRepository passes,
      PaymentGateway gateway,
      PassBook book,
      @Value("${riaride.passes.pending-purchase-timeout}") Duration timeout) {
    this.passes = passes;
    this.gateway = gateway;
    this.book = book;
    this.timeout = timeout;
  }

  /**
   * Confirms or releases every purchase pending for longer than the timeout.
   *
   * <p>Runs every {@code riaride.passes.pending-purchase-check-interval}.
   *
   * @return what this run did
   */
  @Scheduled(
      initialDelayString = "${riaride.passes.pending-purchase-check-interval}",
      fixedDelayString = "${riaride.passes.pending-purchase-check-interval}")
  public Outcome reconcile() {
    var confirmed = 0;
    var released = 0;
    var left = 0;
    for (var passId : passes.findIdsOfPurchasesPendingLongerThan(timeout.toSeconds())) {
      try {
        var paid = gateway.findSucceededPurchase(Pass.providerReference(passId));
        if (paid.isPresent()) {
          if (book.confirmLeftPending(passId, paid.get())) {
            confirmed++;
            log.warn("Pass {} was left pending after its payment; confirmed it", passId);
          }
        } else if (book.releaseLeftPending(passId)) {
          released++;
          log.info("Pass {} was left pending with no payment; released it", passId);
        }
      } catch (TransientPaymentException notNow) {
        left++;
        log.info("Pass {} left pending for now ({})", passId, notNow.reason());
      } catch (RuntimeException failure) {
        left++;
        log.error(
            "Pass {} left pending: {}; retrying on the next run",
            passId,
            failure.getClass().getSimpleName());
      }
    }
    return new Outcome(confirmed, released, left);
  }

  /**
   * What one run did.
   *
   * @param confirmed the passes confirmed with their payment
   * @param released the reservations released, with no payment
   * @param left the passes left pending until the next run
   */
  public record Outcome(int confirmed, int released, int left) {}
}
