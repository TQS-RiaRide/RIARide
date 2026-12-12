package com.riaride.payments.internal.ledger;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.containing;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.github.tomakehurst.wiremock.junit5.WireMockExtension;
import com.riaride.FixedClockConfiguration;
import com.riaride.TestRows;
import com.riaride.TestcontainersConfiguration;
import com.riaride.payments.DepositRefundResult;
import com.riaride.payments.DepositRefunds;
import com.riaride.payments.Money;
import com.riaride.payments.TransientPaymentException;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

// Integration test (Failsafe): refunding a deposit through the Stripe adapter (RIA-114), with
// PostgreSQL in Testcontainers and the Stripe API stubbed by WireMock. The refund goes against the
// purchase's PaymentIntent with the pass's idempotency key: success is recorded once, a failure for
// now records nothing and is retried with the same key, and a refusal for good is recorded FAILED.
@SpringBootTest
@Import({TestcontainersConfiguration.class, FixedClockConfiguration.class})
class DepositRefundIT {

  private static final String REFUNDS = "/v1/refunds";

  @RegisterExtension
  static WireMockExtension stripe =
      WireMockExtension.newInstance().options(wireMockConfig().dynamicPort()).build();

  @DynamicPropertySource
  static void stripeProperties(DynamicPropertyRegistry registry) {
    registry.add("riaride.payments.stripe.api-base", stripe::baseUrl);
  }

  @Autowired private DepositRefunds refunds;

  @Autowired private JdbcTemplate jdbc;

  private UUID passId;
  private String key;

  @BeforeEach
  void givenAPassBoughtWithACard() {
    var stayCode = "DEP" + UUID.randomUUID().toString().substring(0, 5).toUpperCase();
    var guestId = TestRows.guest(jdbc, stayCode, "rita.almeida@example.test");
    passId = TestRows.pass(jdbc, guestId, "CLOSED");
    key = "pass-" + passId + ":deposit";
    jdbc.update(
        """
        insert into payment (id, pass_id, kind, amount_cents, status, provider_ref, idempotency_key,
                             customer_ref, payment_method_ref)
        values (?, ?, 'PURCHASE', 9000, 'SUCCEEDED', 'pi_purchase', ?, 'cus_guest', 'pm_saved_card')
        """,
        UUID.randomUUID(),
        passId,
        "purchase-" + UUID.randomUUID());
  }

  @AfterEach
  void cleanUp() {
    jdbc.update("delete from payment");
    jdbc.update("delete from pass");
    jdbc.update("delete from guest");
    jdbc.update("delete from stay");
  }

  private void givenStripeRefunds(String status) {
    stripe.stubFor(
        post(REFUNDS)
            .willReturn(
                okJson(
                    """
                    {"id": "re_deposit", "object": "refund", "status": "%s",
                     "payment_intent": "pi_purchase", "currency": "eur"}
                    """
                        .formatted(status))));
  }

  private void givenStripeIsDown() {
    stripe.stubFor(
        post(REFUNDS)
            .willReturn(
                aResponse()
                    .withStatus(500)
                    .withHeader("Content-Type", "application/json")
                    .withBody("{\"error\": {\"type\": \"api_error\", \"message\": \"Down.\"}}")));
  }

  private int refundRows(String status) {
    return jdbc.queryForObject(
        "select count(*) from payment where kind = 'DEPOSIT_REFUND' and status = ?",
        Integer.class,
        status);
  }

  @Requirement("RIA-114")
  @Test
  void shouldRefundAgainstThePurchaseWithThePassKey() {
    givenStripeRefunds("succeeded");

    assertThat(refunds.refund(passId, Money.cents(4600), key))
        .isEqualTo(DepositRefundResult.REFUNDED);

    stripe.verify(
        postRequestedFor(urlPathEqualTo(REFUNDS))
            .withHeader("Idempotency-Key", equalTo(key))
            .withRequestBody(containing("payment_intent=pi_purchase"))
            .withRequestBody(containing("amount=4600")));
    assertThat(refundRows("SUCCEEDED")).isEqualTo(1);
  }

  // The same key never refunds twice: the second call is answered from the ledger.
  @Requirement("RIA-114")
  @Test
  void shouldNotRefundTwiceWithTheSameKey() {
    givenStripeRefunds("succeeded");

    refunds.refund(passId, Money.cents(5000), key);
    refunds.refund(passId, Money.cents(5000), key);

    stripe.verify(1, postRequestedFor(urlPathEqualTo(REFUNDS)));
    assertThat(refundRows("SUCCEEDED")).isEqualTo(1);
  }

  @Requirement("RIA-114")
  @Test
  void shouldRetryARefundThatFailedForNowWithTheSameKey() {
    givenStripeIsDown();
    assertThatThrownBy(() -> refunds.refund(passId, Money.cents(5000), key))
        .isInstanceOf(TransientPaymentException.class);
    assertThat(refundRows("SUCCEEDED") + refundRows("FAILED")).isZero();

    stripe.resetMappings();
    givenStripeRefunds("succeeded");

    assertThat(refunds.refund(passId, Money.cents(5000), key))
        .isEqualTo(DepositRefundResult.REFUNDED);
    stripe.verify(
        2, postRequestedFor(urlPathEqualTo(REFUNDS)).withHeader("Idempotency-Key", equalTo(key)));
  }

  @Requirement("RIA-114")
  @Test
  void shouldRecordARefundRefusedForGood() {
    givenStripeRefunds("failed");

    assertThat(refunds.refund(passId, Money.cents(5000), key))
        .isEqualTo(DepositRefundResult.FAILED);
    assertThat(refundRows("FAILED")).isEqualTo(1);
  }
}
