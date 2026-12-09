package com.riaride.payments.internal.ledger;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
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
import com.riaride.payments.Money;
import com.riaride.payments.OvertimeChargeResult;
import com.riaride.payments.OvertimeCharges;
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

// Integration test (Failsafe): an overtime charge when Stripe refuses the backend's own API key
// (RIA-191), with PostgreSQL in Testcontainers and the Stripe API stubbed by WireMock. The card was
// never tried, so nothing is recorded and the charge is thrown back as transient: the listener
// leaves its publication for OvertimeRetryJob, and the retry with the same key charges the guest
// once the key is fixed. Before RIA-191 the charge was recorded FAILED at once and never retried.
@SpringBootTest
@Import({TestcontainersConfiguration.class, FixedClockConfiguration.class})
class OvertimeChargeRefusedKeyIT {

  private static final String PAYMENT_INTENTS = "/v1/payment_intents";

  @RegisterExtension
  static WireMockExtension stripe =
      WireMockExtension.newInstance().options(wireMockConfig().dynamicPort()).build();

  @DynamicPropertySource
  static void stripeProperties(DynamicPropertyRegistry registry) {
    registry.add("riaride.payments.stripe.api-base", stripe::baseUrl);
  }

  @Autowired private OvertimeCharges overtime;

  @Autowired private JdbcTemplate jdbc;

  private UUID passId;

  @BeforeEach
  void givenAPassBoughtWithACardSavedForOffSessionCharges() {
    var stayCode = "KEY" + UUID.randomUUID().toString().substring(0, 5).toUpperCase();
    var guestId = TestRows.guest(jdbc, stayCode, "rita.almeida@example.test");
    passId = TestRows.pass(jdbc, guestId, "INACTIVE");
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

  private void givenStripeRefusesTheKey() {
    stripe.stubFor(
        post(PAYMENT_INTENTS)
            .willReturn(
                aResponse()
                    .withStatus(401)
                    .withHeader("Content-Type", "application/json")
                    .withBody(
                        "{\"error\": {\"type\": \"invalid_request_error\", \"message\": \"Invalid "
                            + "API Key provided: sk_test_****\"}}")));
  }

  private void givenStripeAcceptsTheCharge() {
    stripe.stubFor(
        post(PAYMENT_INTENTS)
            .willReturn(
                okJson(
                    """
                    {"id": "pi_overtime", "object": "payment_intent", "status": "succeeded",
                     "currency": "eur", "customer": "cus_guest", "payment_method": "pm_saved_card"}
                    """)));
  }

  private int overtimeRows(String status) {
    return jdbc.queryForObject(
        "select count(*) from payment where kind = 'OVERTIME' and status = ?",
        Integer.class,
        status);
  }

  @Requirement("RIA-88")
  @Test
  void shouldLeaveTheChargeForTheRetryJobWhenStripeRefusesTheKey() {
    givenStripeRefusesTheKey();
    var key = "trip-" + UUID.randomUUID() + ":overtime";

    assertThatThrownBy(() -> overtime.charge(passId, Money.cents(400), key))
        .isInstanceOf(TransientPaymentException.class);

    assertThat(overtimeRows("FAILED")).isZero();
    assertThat(overtimeRows("SUCCEEDED")).isZero();
  }

  @Requirement("RIA-88")
  @Test
  void shouldChargeTheGuestOnTheRetryOnceTheKeyIsFixed() {
    givenStripeRefusesTheKey();
    var key = "trip-" + UUID.randomUUID() + ":overtime";
    assertThatThrownBy(() -> overtime.charge(passId, Money.cents(400), key))
        .isInstanceOf(TransientPaymentException.class);

    stripe.resetMappings();
    givenStripeAcceptsTheCharge();
    var retried = overtime.charge(passId, Money.cents(400), key);

    assertThat(retried).isEqualTo(OvertimeChargeResult.CHARGED);
    assertThat(overtimeRows("SUCCEEDED")).isEqualTo(1);
    assertThat(overtimeRows("FAILED")).isZero();
    stripe.verify(
        2,
        postRequestedFor(urlPathEqualTo(PAYMENT_INTENTS))
            .withHeader("Idempotency-Key", equalTo(key)));
  }
}
