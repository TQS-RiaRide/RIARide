package com.riaride.payments.internal.stripe;

import com.riaride.payments.OffSessionCharge;
import com.riaride.payments.PaymentGateway;
import com.riaride.payments.PermanentPaymentException;
import com.riaride.payments.PurchaseRequest;
import com.riaride.payments.PurchaseResult;
import com.riaride.payments.RefundRequest;
import com.riaride.payments.RefundResult;
import com.riaride.payments.TransientPaymentException;
import com.stripe.StripeClient;
import com.stripe.exception.StripeException;
import com.stripe.model.PaymentIntent;
import com.stripe.net.RequestOptions;
import com.stripe.param.CustomerCreateParams;
import com.stripe.param.PaymentIntentCreateParams;
import com.stripe.param.PaymentIntentListParams;
import com.stripe.param.PaymentIntentSearchParams;
import com.stripe.param.RefundCreateParams;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

// Stripe test mode adapter (ADR 0008). PaymentIntents are confirmed server-side; the purchase
// creates a Customer and saves the card with setup_future_usage=off_session, and overtime is
// charged off-session to it. The Stripe client never retries: callers decide (see PaymentGateway).
class StripePaymentGateway implements PaymentGateway {

  private static final Logger log = LoggerFactory.getLogger(StripePaymentGateway.class);

  private static final String SUCCEEDED = "succeeded";
  private static final String PROCESSING = "processing";

  // The metadata key a purchase is sent with (PurchaseRequest.reference).
  private static final String REFERENCE = "reference";
  private static final String LATEST_CHARGE = "data.latest_charge";

  // How far back the list of payment intents is read to confirm an empty search: far longer than
  // any purchase can stay pending before the reconciliation job asks about it.
  static final Duration LIST_LOOKBACK = Duration.ofDays(2);
  private static final long LIST_PAGE = 100L;
  private static final String REQUIRES_ACTION = "requires_action";
  // Statuses in which Stripe still lets an intent be cancelled.
  private static final Set<String> CANCELABLE =
      Set.of(
          "requires_payment_method", "requires_confirmation", REQUIRES_ACTION, "requires_capture");

  private final StripeClient stripe;

  StripePaymentGateway(StripeProperties properties) {
    this.stripe =
        StripeClient.builder()
            .setApiKey(properties.secretKey())
            .setApiBase(properties.apiBase())
            .setConnectTimeout(Math.toIntExact(properties.connectTimeout().toMillis()))
            .setReadTimeout(Math.toIntExact(properties.readTimeout().toMillis()))
            .setMaxNetworkRetries(0)
            .build();
  }

  // A Customer is created first. If the payment then fails permanently, that Customer stays in
  // Stripe with no payment: harmless in test mode, and a retry with the same key reuses it.
  @Override
  public PurchaseResult purchase(PurchaseRequest request) {
    try {
      var customer =
          stripe
              .v1()
              .customers()
              .create(
                  CustomerCreateParams.builder()
                      .setDescription("RiaRide " + request.reference())
                      .putMetadata("reference", request.reference())
                      .build(),
                  idempotent(request.idempotencyKey() + "-customer"));
      var intent =
          stripe
              .v1()
              .paymentIntents()
              .create(
                  PaymentIntentCreateParams.builder()
                      .setAmount(request.amount().cents())
                      .setCurrency(request.amount().currencyCode())
                      .setCustomer(customer.getId())
                      .setPaymentMethod(request.paymentMethod())
                      .setDescription("RiaRide " + request.reference())
                      .putMetadata("reference", request.reference())
                      .setConfirm(true)
                      .setSetupFutureUsage(PaymentIntentCreateParams.SetupFutureUsage.OFF_SESSION)
                      .setAutomaticPaymentMethods(noRedirects())
                      .build(),
                  idempotent(request.idempotencyKey()));
      var current = requireSucceeded(intent);
      return new PurchaseResult(current.getId(), customer.getId(), current.getPaymentMethod());
    } catch (StripeException error) {
      throw StripeFailures.classify(error);
    }
  }

  @Override
  public String chargeOffSession(OffSessionCharge charge) {
    try {
      var intent =
          stripe
              .v1()
              .paymentIntents()
              .create(
                  PaymentIntentCreateParams.builder()
                      .setAmount(charge.amount().cents())
                      .setCurrency(charge.amount().currencyCode())
                      .setCustomer(charge.customerRef())
                      .setPaymentMethod(charge.paymentMethodRef())
                      .setConfirm(true)
                      .setOffSession(true)
                      .build(),
                  idempotent(charge.idempotencyKey()));
      return requireSucceeded(intent).getId();
    } catch (StripeException error) {
      throw StripeFailures.classify(error);
    }
  }

  @Override
  public RefundResult refund(RefundRequest request) {
    try {
      var refund =
          stripe
              .v1()
              .refunds()
              .create(
                  RefundCreateParams.builder()
                      .setPaymentIntent(request.paymentRef())
                      .setAmount(request.amount().cents())
                      .build(),
                  idempotent(request.idempotencyKey()));
      return switch (refund.getStatus()) {
        case SUCCEEDED -> new RefundResult(refund.getId(), false);
        case "failed", "canceled" ->
            throw new PermanentPaymentException(
                "refund_failed",
                "Stripe refund " + refund.getId() + " " + refund.getStatus(),
                refund.getId());
        // pending or requires_action: Stripe completes it later.
        default -> new RefundResult(refund.getId(), true);
      };
    } catch (StripeException error) {
      throw StripeFailures.classify(error);
    }
  }

  // Searches the payment intents by the reference the purchase put in their metadata (RIA-174),
  // then, if none succeeded, the list of recent intents, since the search can lag behind. A
  // succeeded intent that was not refunded wins over any other attempt with the same reference;
  // one still processing is transient, so the purchase is asked about again later.
  @Override
  public Optional<PurchaseResult> findSucceededPurchase(String reference) {
    if (reference == null || reference.isBlank()) {
      throw new IllegalArgumentException("A reference is required");
    }
    try {
      var searched =
          stripe
              .v1()
              .paymentIntents()
              .search(
                  PaymentIntentSearchParams.builder()
                      .setQuery("metadata['reference']:'" + quoted(reference) + "'")
                      .addExpand(LATEST_CHARGE)
                      .build());
      var found = succeeded(searched.getData(), reference, false);
      if (found.isPresent()) {
        return found;
      }
      // Stripe's search is not read-after-write: it can lag behind a payment by up to an hour
      // during an outage. An empty answer is checked against the list of payment intents, which
      // is current, before the caller releases the reservation (review of #192).
      var listed =
          stripe
              .v1()
              .paymentIntents()
              .list(
                  PaymentIntentListParams.builder()
                      .setCreated(
                          PaymentIntentListParams.Created.builder()
                              .setGte(Instant.now().minus(LIST_LOOKBACK).getEpochSecond())
                              .build())
                      .setLimit(LIST_PAGE)
                      .addExpand(LATEST_CHARGE)
                      .build());
      return succeeded(listed.autoPagingIterable(), reference, true);
    } catch (StripeException error) {
      throw StripeFailures.classify(error);
    }
  }

  // The payment of these intents for the reference: one that succeeded and was not refunded. A
  // refund leaves the intent succeeded and is only on its charge, so a purchase refunded because
  // its pass could not be stored is not taken as paid (review of #192). An intent still
  // processing may yet succeed, so the purchase is asked about again later.
  private static Optional<PurchaseResult> succeeded(
      Iterable<PaymentIntent> intents, String reference, boolean filterByReference) {
    var processing = false;
    for (var intent : intents) {
      if (filterByReference && !hasReference(intent, reference)) {
        continue;
      }
      if (SUCCEEDED.equals(intent.getStatus()) && !refunded(intent)) {
        return Optional.of(
            new PurchaseResult(intent.getId(), intent.getCustomer(), intent.getPaymentMethod()));
      }
      processing |= PROCESSING.equals(intent.getStatus());
    }
    if (processing) {
      throw new TransientPaymentException(
          PROCESSING, "A Stripe payment for " + reference + " is processing", null);
    }
    return Optional.empty();
  }

  // The search already filters by reference; the list returns every intent, so it is filtered here.
  private static boolean hasReference(PaymentIntent intent, String reference) {
    var metadata = intent.getMetadata();
    return metadata != null && reference.equals(metadata.get(REFERENCE));
  }

  private static boolean refunded(PaymentIntent intent) {
    var charge = intent.getLatestChargeObject();
    if (charge == null) {
      return false;
    }
    return Boolean.TRUE.equals(charge.getRefunded())
        || (charge.getAmountRefunded() != null && charge.getAmountRefunded() > 0);
  }

  // Stripe's search query language escapes a quote inside a quoted value with a backslash.
  private static String quoted(String value) {
    return value.replace("\\", "\\\\").replace("'", "\\'");
  }

  // Card payments only, confirmed without a redirect: the MVP has no return page.
  private static PaymentIntentCreateParams.AutomaticPaymentMethods noRedirects() {
    return PaymentIntentCreateParams.AutomaticPaymentMethods.builder()
        .setEnabled(true)
        .setAllowRedirects(PaymentIntentCreateParams.AutomaticPaymentMethods.AllowRedirects.NEVER)
        .build();
  }

  // A create that reuses an idempotency key gets Stripe's saved response replayed, not the intent's
  // current state, so a retried create keeps saying processing even after the payment settled.
  // A processing intent is therefore read again before deciding. If it is still processing, that
  // is transient and keeps the intent: the caller retries with the same key, and that retry reads
  // the intent again. Any other status is final; the intent is cancelled so it does not stay open
  // at Stripe. requires_action means 3-D Secure, which the MVP has no step for.
  private PaymentIntent requireSucceeded(PaymentIntent created) throws StripeException {
    var intent =
        PROCESSING.equals(created.getStatus())
            ? stripe.v1().paymentIntents().retrieve(created.getId())
            : created;
    var status = intent.getStatus();
    if (SUCCEEDED.equals(status)) {
      return intent;
    }
    if (PROCESSING.equals(status)) {
      throw new TransientPaymentException(
          PROCESSING, "Stripe payment " + intent.getId() + " is processing", intent.getId());
    }
    cancelQuietly(intent);
    var reason = REQUIRES_ACTION.equals(status) ? "authentication_required" : status;
    throw new PermanentPaymentException(
        reason,
        "Stripe payment " + intent.getId() + " did not succeed (" + status + ")",
        intent.getId());
  }

  private void cancelQuietly(PaymentIntent intent) {
    if (!CANCELABLE.contains(intent.getStatus())) {
      return;
    }
    try {
      stripe.v1().paymentIntents().cancel(intent.getId());
    } catch (StripeException failure) {
      log.warn("Could not cancel Stripe payment {} ({})", intent.getId(), failure.getCode());
    }
  }

  private static RequestOptions idempotent(String key) {
    return RequestOptions.builder().setIdempotencyKey(key).build();
  }
}
