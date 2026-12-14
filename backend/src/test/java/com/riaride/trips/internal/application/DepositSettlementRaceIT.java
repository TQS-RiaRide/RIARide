package com.riaride.trips.internal.application;

import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static org.assertj.core.api.Assertions.assertThat;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.github.tomakehurst.wiremock.junit5.WireMockExtension;
import com.riaride.FixedClockConfiguration;
import com.riaride.TestRows;
import com.riaride.TestcontainersConfiguration;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

// Integration test (Failsafe): the deposit of a closed pass is refunded once when two runs of the
// refund job reach it at the same time (BR5, RIA-114), with PostgreSQL in Testcontainers and the
// Stripe API stubbed by WireMock. The first run to record the request wins; the other either finds
// the deposit no longer due or repeats the call with the same idempotency key, which Stripe answers
// with the first refund. Either way the ledger holds one refund and the pass one settled deposit.
// WireMock does not deduplicate by key, as Stripe does, so the test checks the key on every call.
@SpringBootTest
@Import({TestcontainersConfiguration.class, FixedClockConfiguration.class})
class DepositSettlementRaceIT {

  private static final String REFUNDS = "/v1/refunds";

  @RegisterExtension
  static WireMockExtension stripe =
      WireMockExtension.newInstance().options(wireMockConfig().dynamicPort()).build();

  @DynamicPropertySource
  static void stripeProperties(DynamicPropertyRegistry registry) {
    registry.add("riaride.payments.stripe.api-base", stripe::baseUrl);
  }

  @Autowired private DepositRefundJob refundJob;

  @Autowired private JdbcTemplate jdbc;

  private UUID passId;
  private String key;

  @BeforeEach
  void givenAClosedPassWithAHeldDeposit() {
    cleanUp();
    stripe.resetAll();
    var stayCode = "DRR" + UUID.randomUUID().toString().substring(0, 5).toUpperCase();
    var guestId = TestRows.guest(jdbc, stayCode, "refund.race@example.test");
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
    stripe.stubFor(
        post(REFUNDS)
            .willReturn(
                okJson(
                    """
                    {"id": "re_deposit", "object": "refund", "status": "succeeded",
                     "payment_intent": "pi_purchase", "currency": "eur"}
                    """)));
  }

  @AfterEach
  void cleanUp() {
    jdbc.update("delete from payment");
    jdbc.update("delete from pass");
    jdbc.update("delete from guest");
    jdbc.update("delete from stay");
  }

  @Requirement("RIA-114")
  @RepeatedTest(5)
  void shouldRefundTheDepositOnceWhenTwoRunsOfTheJobReachItTogether() throws Exception {
    var go = new CountDownLatch(1);
    var first = CompletableFuture.runAsync(() -> run(go));
    var second = CompletableFuture.runAsync(() -> run(go));

    go.countDown();
    CompletableFuture.allOf(first, second).get(15, TimeUnit.SECONDS);

    assertThat(
            jdbc.queryForObject(
                """
                select count(*) from payment
                where kind = 'DEPOSIT_REFUND' and status = 'SUCCEEDED'
                """,
                Integer.class))
        .isEqualTo(1);
    assertThat(
            jdbc.queryForObject(
                "select deposit_status from pass where id = ?", String.class, passId))
        .isEqualTo("REFUNDED");
    var refundCalls =
        stripe.countRequestsMatching(postRequestedFor(urlPathEqualTo(REFUNDS)).build());
    var keyedCalls =
        stripe.countRequestsMatching(
            postRequestedFor(urlPathEqualTo(REFUNDS))
                .withHeader("Idempotency-Key", equalTo(key))
                .build());
    assertThat(refundCalls.getCount()).isBetween(1, 2);
    assertThat(keyedCalls.getCount()).isEqualTo(refundCalls.getCount());
  }

  private void run(CountDownLatch go) {
    try {
      if (!go.await(5, TimeUnit.SECONDS)) {
        throw new IllegalStateException("Timed out waiting for the other thread");
      }
    } catch (InterruptedException interrupted) {
      Thread.currentThread().interrupt();
      throw new IllegalStateException(interrupted);
    }
    refundJob.settleDeposits();
  }
}
