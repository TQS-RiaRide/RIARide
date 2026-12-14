package com.riaride.payments.internal.stripe;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.containing;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.notContaining;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathMatching;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.github.tomakehurst.wiremock.http.Fault;
import com.github.tomakehurst.wiremock.junit5.WireMockExtension;
import com.riaride.payments.Money;
import com.riaride.payments.OffSessionCharge;
import com.riaride.payments.PaymentException;
import com.riaride.payments.PermanentPaymentException;
import com.riaride.payments.PurchaseRequest;
import com.riaride.payments.RefundRequest;
import com.riaride.payments.RefundResult;
import com.riaride.payments.TransientPaymentException;
import java.time.Duration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

// Integration test (Failsafe): the Stripe adapter against WireMock stubs of the Stripe API,
// so CI needs no network or Stripe key (ADR 0008, QA Manual 5.2). The stubs cover success and
// both kinds of failure the adapter must classify.
class StripePaymentGatewayIT {

  private static final String API_KEY = "sk_test_wiremock_only";
  private static final String CUSTOMERS = "/v1/customers";
  private static final String PAYMENT_INTENTS = "/v1/payment_intents";
  private static final String REFUNDS = "/v1/refunds";
  private static final String SEARCH = "/v1/payment_intents/search";

  private static final String CUSTOMER =
      """
      {"id": "cus_rita", "object": "customer"}
      """;
  private static final String SUCCEEDED =
      """
      {"id": "pi_purchase", "object": "payment_intent", "status": "succeeded", "amount": 7500,
       "currency": "eur", "customer": "cus_rita", "payment_method": "pm_saved_card"}
      """;
  private static final String REQUIRES_ACTION =
      """
      {"id": "pi_3ds", "object": "payment_intent", "status": "requires_action", "amount": 7500,
       "currency": "eur", "customer": "cus_rita", "payment_method": "pm_saved_card"}
      """;
  private static final String PROCESSING =
      """
      {"id": "pi_processing", "object": "payment_intent", "status": "processing", "amount": 7500,
       "currency": "eur", "customer": "cus_rita", "payment_method": "pm_saved_card"}
      """;
  private static final String REQUIRES_PAYMENT_METHOD =
      """
      {"id": "pi_refused", "object": "payment_intent", "status": "requires_payment_method",
        "amount": 7500,
       "currency": "eur", "customer": "cus_rita"}
      """;
  private static final String CANCELED =
      """
      {"id": "pi_3ds", "object": "payment_intent", "status": "canceled"}
      """;
  private static final String REFUND =
      """
      {"id": "re_deposit", "object": "refund", "status": "succeeded", "amount": 5000,
       "payment_intent": "pi_purchase"}
      """;
  private static final String SERVER_ERROR =
      """
      {"error": {"type": "api_error", "message": "Something went wrong."}}
      """;

  @RegisterExtension
  static WireMockExtension stripe =
      WireMockExtension.newInstance().options(wireMockConfig().dynamicPort()).build();

  private StripePaymentGateway gateway;

  @BeforeEach
  void setUp() {
    var properties =
        new StripeProperties(
            API_KEY, stripe.baseUrl(), Duration.ofSeconds(2), Duration.ofMillis(500));
    gateway = new StripePaymentGateway(properties);
  }

  private static PurchaseRequest purchase() {
    return new PurchaseRequest(Money.euros(75, 0), "pm_card_visa", "pass-7f3c2a", "purchase-1");
  }

  private static String cardError(String code) {
    return """
    {"error": {"type": "card_error", "code": "%s", "decline_code": "%s",
      "message": "The card was not charged."}}
    """
        .formatted(code, code);
  }

  private void givenCustomerIsCreated() {
    stripe.stubFor(post(CUSTOMERS).willReturn(okJson(CUSTOMER)));
  }

  @Requirement("RIA-52")
  @Test
  void shouldChargePurchaseAndSaveCardForLaterOffSessionCharges() {
    givenCustomerIsCreated();
    stripe.stubFor(post(PAYMENT_INTENTS).willReturn(okJson(SUCCEEDED)));

    var result = gateway.purchase(purchase());

    assertThat(result.paymentRef()).isEqualTo("pi_purchase");
    assertThat(result.customerRef()).isEqualTo("cus_rita");
    assertThat(result.paymentMethodRef()).isEqualTo("pm_saved_card");
    stripe.verify(
        postRequestedFor(urlPathEqualTo(PAYMENT_INTENTS))
            .withRequestBody(containing("amount=7500"))
            .withRequestBody(containing("currency=eur"))
            .withRequestBody(containing("customer=cus_rita"))
            .withRequestBody(containing("payment_method=pm_card_visa"))
            .withRequestBody(containing("confirm=true"))
            .withRequestBody(containing("setup_future_usage=off_session")));
  }

  // One key per operation, so a retried request never charges twice (ADR 0008).
  @Requirement("RIA-52")
  @Test
  void shouldSendIdempotencyKeysWithEveryRequest() {
    givenCustomerIsCreated();
    stripe.stubFor(post(PAYMENT_INTENTS).willReturn(okJson(SUCCEEDED)));

    gateway.purchase(purchase());

    stripe.verify(
        postRequestedFor(urlPathEqualTo(CUSTOMERS))
            .withHeader("Idempotency-Key", equalTo("purchase-1-customer")));
    stripe.verify(
        postRequestedFor(urlPathEqualTo(PAYMENT_INTENTS))
            .withHeader("Idempotency-Key", equalTo("purchase-1")));
  }

  @Requirement("RIA-52")
  @Test
  void shouldAuthenticateWithTheConfiguredSecretKey() {
    givenCustomerIsCreated();
    stripe.stubFor(post(PAYMENT_INTENTS).willReturn(okJson(SUCCEEDED)));

    gateway.purchase(purchase());

    stripe.verify(
        postRequestedFor(urlPathEqualTo(PAYMENT_INTENTS))
            .withHeader("Authorization", equalTo("Bearer " + API_KEY)));
  }

  @Requirement("RIA-52")
  @Test
  void shouldReportDeclinedCardAsPermanentFailure() {
    givenCustomerIsCreated();
    stripe.stubFor(
        post(PAYMENT_INTENTS)
            .willReturn(
                aResponse()
                    .withStatus(402)
                    .withHeader("Content-Type", "application/json")
                    .withBody(cardError("card_declined"))));

    assertThatThrownBy(() -> gateway.purchase(purchase()))
        .isInstanceOfSatisfying(
            PermanentPaymentException.class,
            failure -> assertThat(failure.reason()).isEqualTo("card_declined"));
  }

  // The MVP has no UI step for 3-D Secure, so a payment that needs it cannot complete.
  @Requirement("RIA-52")
  @Test
  void shouldReportPurchaseThatNeedsAuthenticationAsPermanentFailure() {
    givenCustomerIsCreated();
    stripe.stubFor(post(PAYMENT_INTENTS).willReturn(okJson(REQUIRES_ACTION)));
    stripe.stubFor(post(PAYMENT_INTENTS + "/pi_3ds/cancel").willReturn(okJson(CANCELED)));

    assertThatThrownBy(() -> gateway.purchase(purchase()))
        .isInstanceOfSatisfying(
            PermanentPaymentException.class,
            failure -> {
              assertThat(failure.reason()).isEqualTo("authentication_required");
              assertThat(failure.paymentRef()).contains("pi_3ds");
            });
    // The intent is cancelled, so it does not stay open at Stripe.
    stripe.verify(postRequestedFor(urlPathEqualTo(PAYMENT_INTENTS + "/pi_3ds/cancel")));
  }

  @Requirement("RIA-52")
  @Test
  void shouldReportStripeServerErrorAsTransientFailure() {
    givenCustomerIsCreated();
    stripe.stubFor(
        post(PAYMENT_INTENTS)
            .willReturn(
                aResponse()
                    .withStatus(500)
                    .withHeader("Content-Type", "application/json")
                    .withBody(
                        "{\"error\": {\"type\": \"api_error\", \"message\": \"Something went "
                            + "wrong.\"}}")));

    assertThatThrownBy(() -> gateway.purchase(purchase()))
        .isInstanceOf(TransientPaymentException.class);
  }

  // Stripe refuses the backend's own key (wrong, revoked or expired): the card was never tried,
  // and the charge can succeed once the key is fixed (RIA-191).
  @Requirement("RIA-52")
  @Test
  void shouldReportRefusedApiKeyAsTransientFailure() {
    stripe.stubFor(
        post(CUSTOMERS)
            .willReturn(
                aResponse()
                    .withStatus(401)
                    .withHeader("Content-Type", "application/json")
                    .withBody(
                        "{\"error\": {\"type\": \"invalid_request_error\", \"message\": \"Invalid "
                            + "API Key provided: sk_test_****\"}}")));

    assertThatThrownBy(() -> gateway.purchase(purchase()))
        .isInstanceOf(TransientPaymentException.class);
  }

  @Requirement("RIA-52")
  @Test
  void shouldReportRateLimitAsTransientFailure() {
    givenCustomerIsCreated();
    stripe.stubFor(
        post(PAYMENT_INTENTS)
            .willReturn(
                aResponse()
                    .withStatus(429)
                    .withHeader("Content-Type", "application/json")
                    .withBody(
                        "{\"error\": {\"type\": \"invalid_request_error\", \"code\": "
                            + "\"rate_limit\", \"message\": \"Too many requests.\"}}")));

    assertThatThrownBy(() -> gateway.purchase(purchase()))
        .isInstanceOf(TransientPaymentException.class);
  }

  @Requirement("RIA-52")
  @Test
  void shouldReportDroppedConnectionAsTransientFailure() {
    givenCustomerIsCreated();
    stripe.stubFor(
        post(PAYMENT_INTENTS).willReturn(aResponse().withFault(Fault.CONNECTION_RESET_BY_PEER)));

    assertThatThrownBy(() -> gateway.purchase(purchase()))
        .isInstanceOf(TransientPaymentException.class);
  }

  @Requirement("RIA-52")
  @Test
  void shouldReportSlowResponseAsTransientFailure() {
    givenCustomerIsCreated();
    stripe.stubFor(post(PAYMENT_INTENTS).willReturn(okJson(SUCCEEDED).withFixedDelay(2_000)));

    assertThatThrownBy(() -> gateway.purchase(purchase()))
        .isInstanceOf(TransientPaymentException.class);
  }

  // The adapter does not retry on its own: the caller decides (ADR 0008).
  @Requirement("RIA-52")
  @Test
  void shouldNotRetryAFailedRequestItself() {
    givenCustomerIsCreated();
    stripe.stubFor(
        post(PAYMENT_INTENTS)
            .willReturn(
                aResponse()
                    .withStatus(500)
                    .withHeader("Content-Type", "application/json")
                    .withBody(
                        "{\"error\": {\"type\": \"api_error\", \"message\": \"Something went "
                            + "wrong.\"}}")));

    assertThatThrownBy(() -> gateway.purchase(purchase()))
        .isInstanceOf(TransientPaymentException.class);
    stripe.verify(1, postRequestedFor(urlPathEqualTo(PAYMENT_INTENTS)));
  }

  @Requirement("RIA-52")
  @Test
  void shouldChargeOvertimeOffSessionToTheSavedCard() {
    stripe.stubFor(
        post(PAYMENT_INTENTS).willReturn(okJson(SUCCEEDED.replace("pi_purchase", "pi_overtime"))));

    var paymentRef =
        gateway.chargeOffSession(
            new OffSessionCharge("cus_rita", "pm_saved_card", Money.cents(250), "overtime-1"));

    assertThat(paymentRef).isEqualTo("pi_overtime");
    stripe.verify(
        postRequestedFor(urlPathEqualTo(PAYMENT_INTENTS))
            .withHeader("Idempotency-Key", equalTo("overtime-1"))
            .withRequestBody(containing("amount=250"))
            .withRequestBody(containing("customer=cus_rita"))
            .withRequestBody(containing("payment_method=pm_saved_card"))
            .withRequestBody(containing("confirm=true"))
            .withRequestBody(containing("off_session=true"))
            .withRequestBody(notContaining("setup_future_usage")));
  }

  // When the bank asks for authentication, overtime comes out of the deposit instead (ADR 0008).
  @Requirement("RIA-52")
  @Test
  void shouldReportOffSessionChargeThatNeedsAuthenticationAsPermanentFailure() {
    stripe.stubFor(
        post(PAYMENT_INTENTS)
            .willReturn(
                aResponse()
                    .withStatus(402)
                    .withHeader("Content-Type", "application/json")
                    .withBody(cardError("authentication_required"))));
    var charge = new OffSessionCharge("cus_rita", "pm_saved_card", Money.cents(250), "overtime-1");

    assertThatThrownBy(() -> gateway.chargeOffSession(charge))
        .isInstanceOfSatisfying(
            PermanentPaymentException.class,
            failure -> assertThat(failure.reason()).isEqualTo("authentication_required"));
  }

  @Requirement("RIA-52")
  @Test
  void shouldRefundPartOfAPayment() {
    stripe.stubFor(post(REFUNDS).willReturn(okJson(REFUND)));

    var refund =
        gateway.refund(new RefundRequest("pi_purchase", Money.cents(5000), "deposit-refund-1"));

    assertThat(refund).isEqualTo(new RefundResult("re_deposit", false));
    stripe.verify(
        postRequestedFor(urlPathEqualTo(REFUNDS))
            .withHeader("Idempotency-Key", equalTo("deposit-refund-1"))
            .withRequestBody(containing("payment_intent=pi_purchase"))
            .withRequestBody(containing("amount=5000")));
  }

  // Only an opaque reference goes to Stripe, never a guest's name (QA Manual 3.1: personal data).
  @Requirement("RIA-52")
  @Test
  void shouldSendOnlyTheOpaqueReferenceToStripe() {
    givenCustomerIsCreated();
    stripe.stubFor(post(PAYMENT_INTENTS).willReturn(okJson(SUCCEEDED)));

    gateway.purchase(purchase());

    stripe.verify(
        postRequestedFor(urlPathEqualTo(CUSTOMERS)).withRequestBody(containing("pass-7f3c2a")));
    stripe.verify(
        postRequestedFor(urlPathEqualTo(PAYMENT_INTENTS))
            .withRequestBody(containing("pass-7f3c2a")));
  }

  // processing may still succeed: a caller that gave up and retried with a new key could charge
  // twice. While the current intent is still processing it is transient, so the caller retries
  // with the same key, and it carries the intent.
  @Requirement("RIA-52")
  @Test
  void shouldReportProcessingPaymentAsTransientWithItsReference() {
    givenCustomerIsCreated();
    stripe.stubFor(post(PAYMENT_INTENTS).willReturn(okJson(PROCESSING)));
    stripe.stubFor(get(PAYMENT_INTENTS + "/pi_processing").willReturn(okJson(PROCESSING)));

    assertThatThrownBy(() -> gateway.purchase(purchase()))
        .isInstanceOfSatisfying(
            TransientPaymentException.class,
            failure -> {
              assertThat(failure.reason()).isEqualTo("processing");
              assertThat(failure.paymentRef()).contains("pi_processing");
            });
    stripe.verify(0, postRequestedFor(urlPathMatching(PAYMENT_INTENTS + "/.*/cancel")));
  }

  // A retry with the same idempotency key makes Stripe replay the saved create response, which
  // still says processing even after the payment succeeded. The adapter must read the intent's
  // current status, or every retry fails again.
  @Requirement("RIA-52")
  @Test
  void shouldReportPurchaseAsSucceededWhenReplayedProcessingIntentHasSinceSucceeded() {
    givenCustomerIsCreated();
    stripe.stubFor(
        post(PAYMENT_INTENTS)
            .willReturn(okJson(PROCESSING).withHeader("Idempotent-Replayed", "true")));
    stripe.stubFor(
        get(PAYMENT_INTENTS + "/pi_processing")
            .willReturn(okJson(SUCCEEDED.replace("pi_purchase", "pi_processing"))));

    var result = gateway.purchase(purchase());

    assertThat(result.paymentRef()).isEqualTo("pi_processing");
    assertThat(result.customerRef()).isEqualTo("cus_rita");
    assertThat(result.paymentMethodRef()).isEqualTo("pm_saved_card");
    stripe.verify(getRequestedFor(urlPathEqualTo(PAYMENT_INTENTS + "/pi_processing")));
  }

  @Requirement("RIA-52")
  @Test
  void shouldReportOffSessionChargeAsSucceededWhenReplayedProcessingIntentHasSinceSucceeded() {
    stripe.stubFor(
        post(PAYMENT_INTENTS)
            .willReturn(okJson(PROCESSING).withHeader("Idempotent-Replayed", "true")));
    stripe.stubFor(
        get(PAYMENT_INTENTS + "/pi_processing")
            .willReturn(okJson(SUCCEEDED.replace("pi_purchase", "pi_processing"))));

    var paymentRef =
        gateway.chargeOffSession(
            new OffSessionCharge("cus_rita", "pm_saved_card", Money.cents(250), "overtime-1"));

    assertThat(paymentRef).isEqualTo("pi_processing");
  }

  // The payment can also fail while processing: the current intent then decides, and it is
  // cancelled.
  @Requirement("RIA-52")
  @Test
  void shouldReportPermanentFailureWhenProcessingIntentHasSinceFailed() {
    givenCustomerIsCreated();
    stripe.stubFor(post(PAYMENT_INTENTS).willReturn(okJson(PROCESSING)));
    stripe.stubFor(
        get(PAYMENT_INTENTS + "/pi_processing")
            .willReturn(okJson(REQUIRES_PAYMENT_METHOD.replace("pi_refused", "pi_processing"))));
    stripe.stubFor(post(PAYMENT_INTENTS + "/pi_processing/cancel").willReturn(okJson(CANCELED)));

    assertThatThrownBy(() -> gateway.purchase(purchase()))
        .isInstanceOfSatisfying(
            PermanentPaymentException.class,
            failure -> assertThat(failure.reason()).isEqualTo("requires_payment_method"));
    stripe.verify(postRequestedFor(urlPathEqualTo(PAYMENT_INTENTS + "/pi_processing/cancel")));
  }

  @Requirement("RIA-52")
  @Test
  void shouldCancelAndReportPaymentLeftWaitingForAnotherCard() {
    givenCustomerIsCreated();
    stripe.stubFor(post(PAYMENT_INTENTS).willReturn(okJson(REQUIRES_PAYMENT_METHOD)));
    stripe.stubFor(post(PAYMENT_INTENTS + "/pi_refused/cancel").willReturn(okJson(CANCELED)));

    assertThatThrownBy(() -> gateway.purchase(purchase()))
        .isInstanceOfSatisfying(
            PermanentPaymentException.class,
            failure -> assertThat(failure.reason()).isEqualTo("requires_payment_method"));
    stripe.verify(postRequestedFor(urlPathEqualTo(PAYMENT_INTENTS + "/pi_refused/cancel")));
  }

  @Requirement("RIA-52")
  @Test
  void shouldReportCustomerCreationFailureWithoutChargingAnything() {
    stripe.stubFor(
        post(CUSTOMERS)
            .willReturn(
                aResponse()
                    .withStatus(500)
                    .withHeader("Content-Type", "application/json")
                    .withBody(SERVER_ERROR)));

    assertThatThrownBy(() -> gateway.purchase(purchase()))
        .isInstanceOf(TransientPaymentException.class);
    stripe.verify(0, postRequestedFor(urlPathEqualTo(PAYMENT_INTENTS)));
  }

  @Requirement("RIA-52")
  @Test
  void shouldReportIdempotencyKeyInUseAsTransient() {
    givenCustomerIsCreated();
    stripe.stubFor(
        post(PAYMENT_INTENTS)
            .willReturn(
                aResponse()
                    .withStatus(409)
                    .withHeader("Content-Type", "application/json")
                    .withBody(
                        "{\"error\": {\"type\": \"idempotency_error\", \"code\": "
                            + "\"idempotency_key_in_use\", \"message\": \"There is currently "
                            + "another in-progress request using this key.\"}}")));

    assertThatThrownBy(() -> gateway.purchase(purchase()))
        .isInstanceOf(TransientPaymentException.class);
  }

  @Requirement("RIA-52")
  @Test
  void shouldReportOffSessionServerErrorAsTransient() {
    stripe.stubFor(
        post(PAYMENT_INTENTS)
            .willReturn(
                aResponse()
                    .withStatus(500)
                    .withHeader("Content-Type", "application/json")
                    .withBody(SERVER_ERROR)));
    var charge = new OffSessionCharge("cus_rita", "pm_saved_card", Money.cents(250), "overtime-1");

    assertThatThrownBy(() -> gateway.chargeOffSession(charge))
        .isInstanceOf(TransientPaymentException.class);
  }

  @Requirement("RIA-52")
  @Test
  void shouldReportSlowOffSessionChargeAsTransient() {
    stripe.stubFor(post(PAYMENT_INTENTS).willReturn(okJson(SUCCEEDED).withFixedDelay(2_000)));
    var charge = new OffSessionCharge("cus_rita", "pm_saved_card", Money.cents(250), "overtime-1");

    assertThatThrownBy(() -> gateway.chargeOffSession(charge))
        .isInstanceOf(TransientPaymentException.class);
  }

  @Requirement("RIA-52")
  @Test
  void shouldReportRefundOfUnknownPaymentAsPermanent() {
    stripe.stubFor(
        post(REFUNDS)
            .willReturn(
                aResponse()
                    .withStatus(404)
                    .withHeader("Content-Type", "application/json")
                    .withBody(
                        "{\"error\": {\"type\": \"invalid_request_error\", \"code\": "
                            + "\"resource_missing\", \"message\": \"No such payment_intent.\"}}")));
    var refund = new RefundRequest("pi_unknown", Money.cents(5000), "deposit-refund-1");

    assertThatThrownBy(() -> gateway.refund(refund))
        .isInstanceOfSatisfying(
            PermanentPaymentException.class,
            failure -> assertThat(failure.reason()).isEqualTo("resource_missing"));
  }

  @Requirement("RIA-52")
  @Test
  void shouldReportRefundAboveThePaidAmountAsPermanent() {
    stripe.stubFor(
        post(REFUNDS)
            .willReturn(
                aResponse()
                    .withStatus(400)
                    .withHeader("Content-Type", "application/json")
                    .withBody(
                        "{\"error\": {\"type\": \"invalid_request_error\", \"code\": "
                            + "\"charge_exceeds_source_limit\", \"message\": \"Refund amount is "
                            + "greater than the charge.\"}}")));
    var refund = new RefundRequest("pi_purchase", Money.cents(999_999), "deposit-refund-1");

    assertThatThrownBy(() -> gateway.refund(refund)).isInstanceOf(PermanentPaymentException.class);
  }

  @Requirement("RIA-52")
  @Test
  void shouldReportPendingRefundAsPending() {
    stripe.stubFor(
        post(REFUNDS).willReturn(okJson(REFUND.replace("\"succeeded\"", "\"pending\""))));

    var refund =
        gateway.refund(new RefundRequest("pi_purchase", Money.cents(5000), "deposit-refund-1"));

    assertThat(refund).isEqualTo(new RefundResult("re_deposit", true));
  }

  @Requirement("RIA-52")
  @Test
  void shouldReportFailedRefundAsPermanent() {
    stripe.stubFor(post(REFUNDS).willReturn(okJson(REFUND.replace("\"succeeded\"", "\"failed\""))));
    var refund = new RefundRequest("pi_purchase", Money.cents(5000), "deposit-refund-1");

    assertThatThrownBy(() -> gateway.refund(refund))
        .isInstanceOfSatisfying(
            PermanentPaymentException.class,
            failure -> {
              assertThat(failure.reason()).isEqualTo("refund_failed");
              assertThat(failure.paymentRef()).contains("re_deposit");
            });
  }

  @Requirement("RIA-52")
  @Test
  void shouldNeverPutTheSecretKeyInAFailureMessage() {
    stripe.stubFor(
        post(CUSTOMERS)
            .willReturn(
                aResponse()
                    .withStatus(401)
                    .withHeader("Content-Type", "application/json")
                    .withBody(
                        "{\"error\": {\"type\": \"invalid_request_error\", \"message\": \"Invalid "
                            + "API Key provided: "
                            + API_KEY
                            + "\"}}")));

    assertThatThrownBy(() -> gateway.purchase(purchase()))
        .isInstanceOf(PaymentException.class)
        .satisfies(failure -> {
          for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
            assertThat(String.valueOf(cause.getMessage())).doesNotContain(API_KEY);
          }
        });
  }

  // RIA-174: a purchase left pending is asked about by the reference it was sent with.
  private static String searchResult(String... intents) {
    return """
    {"object": "search_result", "url": "/v1/payment_intents/search", "has_more": false,
     "data": [%s]}
    """
        .formatted(String.join(", ", intents));
  }

  // The list of recent payment intents, which confirms an empty search (review of #192).
  private static void listAnswers(String... intents) {
    stripe.stubFor(
        get(urlPathEqualTo(PAYMENT_INTENTS))
            .willReturn(
                okJson(
                    """
                    {"object": "list", "url": "/v1/payment_intents", "has_more": false,
                     "data": [%s]}
                    """
                        .formatted(String.join(", ", intents)))));
  }

  // An intent as the list returns it: with the reference the purchase was sent with, and its
  // latest charge expanded.
  private static String listed(String id, String status, String reference, boolean refunded) {
    return """
    {"id": "%s", "object": "payment_intent", "status": "%s", "amount": 7500, "currency": "eur",
     "customer": "cus_rita", "payment_method": "pm_saved_card",
     "metadata": {"reference": "%s"},
     "latest_charge": {"id": "ch_%s", "object": "charge", "refunded": %s,
                       "amount_refunded": %d}}
    """
        .formatted(id, status, reference, id, refunded, refunded ? 7500 : 0);
  }

  @Requirement("RIA-174")
  @Test
  void shouldFindTheSucceededPurchaseByItsReference() {
    stripe.stubFor(get(urlPathEqualTo(SEARCH)).willReturn(okJson(searchResult(SUCCEEDED))));

    var found = gateway.findSucceededPurchase("pass-7f3c2a");

    assertThat(found)
        .hasValueSatisfying(result -> {
          assertThat(result.paymentRef()).isEqualTo("pi_purchase");
          assertThat(result.customerRef()).isEqualTo("cus_rita");
          assertThat(result.paymentMethodRef()).isEqualTo("pm_saved_card");
        });
    stripe.verify(
        getRequestedFor(urlPathEqualTo(SEARCH))
            .withQueryParam("query", equalTo("metadata['reference']:'pass-7f3c2a'")));
  }

  // A refused attempt and a later successful one with the same reference: the success counts.
  @Requirement("RIA-174")
  @Test
  void shouldPreferTheSucceededPaymentOverAFailedAttempt() {
    stripe.stubFor(
        get(urlPathEqualTo(SEARCH))
            .willReturn(okJson(searchResult(REQUIRES_PAYMENT_METHOD, SUCCEEDED))));

    assertThat(gateway.findSucceededPurchase("pass-7f3c2a"))
        .map(result -> result.paymentRef())
        .contains("pi_purchase");
  }

  @Requirement("RIA-174")
  @Test
  void shouldFindNothingWhenNoPaymentHasTheReference() {
    stripe.stubFor(get(urlPathEqualTo(SEARCH)).willReturn(okJson(searchResult())));
    listAnswers();

    assertThat(gateway.findSucceededPurchase("pass-7f3c2a")).isEmpty();
  }

  @Requirement("RIA-174")
  @Test
  void shouldFindNothingWhenEveryPaymentWithTheReferenceFailed() {
    stripe.stubFor(
        get(urlPathEqualTo(SEARCH))
            .willReturn(okJson(searchResult(REQUIRES_PAYMENT_METHOD, CANCELED))));
    listAnswers();

    assertThat(gateway.findSucceededPurchase("pass-7f3c2a")).isEmpty();
  }

  // A payment still processing may yet succeed, so the purchase is asked about again later.
  @Requirement("RIA-174")
  @Test
  void shouldTreatAProcessingPaymentAsTransient() {
    stripe.stubFor(get(urlPathEqualTo(SEARCH)).willReturn(okJson(searchResult(PROCESSING))));

    assertThatThrownBy(() -> gateway.findSucceededPurchase("pass-7f3c2a"))
        .isInstanceOf(TransientPaymentException.class);
  }

  @Requirement("RIA-174")
  @Test
  void shouldTreatAServerErrorDuringTheLookupAsTransient() {
    stripe.stubFor(
        get(urlPathEqualTo(SEARCH))
            .willReturn(
                aResponse()
                    .withStatus(500)
                    .withHeader("Content-Type", "application/json")
                    .withBody(SERVER_ERROR)));

    assertThatThrownBy(() -> gateway.findSucceededPurchase("pass-7f3c2a"))
        .isInstanceOf(TransientPaymentException.class);
  }

  // The reference goes inside a quoted value of Stripe's query language.
  @Requirement("RIA-174")
  @Test
  void shouldEscapeAQuoteInTheReference() {
    stripe.stubFor(get(urlPathEqualTo(SEARCH)).willReturn(okJson(searchResult())));
    listAnswers();

    gateway.findSucceededPurchase("pass-o'neil");

    stripe.verify(
        getRequestedFor(urlPathEqualTo(SEARCH))
            .withQueryParam("query", equalTo("metadata['reference']:'pass-o\\'neil'")));
  }

  // Review of #192: a refund leaves the intent succeeded and is only on its charge. A purchase
  // refunded because its pass could not be stored is not paid, so its reservation can be released.
  @Requirement("RIA-174")
  @Test
  void shouldNotCountAPaymentThatWasRefunded() {
    stripe.stubFor(
        get(urlPathEqualTo(SEARCH))
            .willReturn(
                okJson(searchResult(listed("pi_purchase", "succeeded", "pass-7f3c2a", true)))));
    listAnswers(listed("pi_purchase", "succeeded", "pass-7f3c2a", true));

    assertThat(gateway.findSucceededPurchase("pass-7f3c2a")).isEmpty();
  }

  @Requirement("RIA-174")
  @Test
  void shouldCountASucceededPaymentWhoseChargeWasNotRefunded() {
    stripe.stubFor(
        get(urlPathEqualTo(SEARCH))
            .willReturn(
                okJson(searchResult(listed("pi_purchase", "succeeded", "pass-7f3c2a", false)))));

    assertThat(gateway.findSucceededPurchase("pass-7f3c2a"))
        .map(result -> result.paymentRef())
        .contains("pi_purchase");
  }

  // Review of #192: Stripe's search can lag behind a payment during an outage, so an empty search
  // is checked against the list of recent payment intents, which is current.
  @Requirement("RIA-174")
  @Test
  void shouldFindAPaymentThatTheSearchDoesNotShowYet() {
    stripe.stubFor(get(urlPathEqualTo(SEARCH)).willReturn(okJson(searchResult())));
    listAnswers(
        listed("pi_other", "succeeded", "pass-0a1b2c", false),
        listed("pi_late", "succeeded", "pass-7f3c2a", false));

    assertThat(gateway.findSucceededPurchase("pass-7f3c2a"))
        .map(result -> result.paymentRef())
        .contains("pi_late");
    stripe.verify(getRequestedFor(urlPathEqualTo(PAYMENT_INTENTS)));
  }

  // The list holds every recent intent: one with another reference is another purchase.
  @Requirement("RIA-174")
  @Test
  void shouldNotTakeAListedPaymentOfAnotherPurchase() {
    stripe.stubFor(get(urlPathEqualTo(SEARCH)).willReturn(okJson(searchResult())));
    listAnswers(listed("pi_other", "succeeded", "pass-0a1b2c", false));

    assertThat(gateway.findSucceededPurchase("pass-7f3c2a")).isEmpty();
  }

  @Requirement("RIA-174")
  @Test
  void shouldTreatAListedPaymentStillProcessingAsTransient() {
    stripe.stubFor(get(urlPathEqualTo(SEARCH)).willReturn(okJson(searchResult())));
    listAnswers(listed("pi_late", "processing", "pass-7f3c2a", false));

    assertThatThrownBy(() -> gateway.findSucceededPurchase("pass-7f3c2a"))
        .isInstanceOf(TransientPaymentException.class);
  }
}
