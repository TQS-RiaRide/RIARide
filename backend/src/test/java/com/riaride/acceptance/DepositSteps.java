package com.riaride.acceptance;

import static com.github.tomakehurst.wiremock.client.WireMock.containing;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static org.assertj.core.api.Assertions.assertThat;

import com.riaride.trips.internal.application.DepositRefundJob;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import java.math.BigDecimal;
import org.springframework.jdbc.core.JdbcTemplate;

// Steps for RIA-114 (deposit refund). The refund goes back to the purchase's payment in the payment
// sandbox, with the pass's own idempotency key, so it is never made twice.
public class DepositSteps {

  private static final String REFUNDS = "/v1/refunds";

  private final JdbcTemplate jdbc;
  private final DepositRefundJob refundJob;

  public DepositSteps(JdbcTemplate jdbc, DepositRefundJob refundJob) {
    this.jdbc = jdbc;
    this.refundJob = refundJob;
  }

  private String depositKey() {
    return "pass-" + jdbc.queryForObject("select id::text from pass", String.class) + ":deposit";
  }

  @Given("the payment sandbox accepts refunds")
  public void thePaymentSandboxAcceptsRefunds() {
    CucumberSpringConfiguration.STRIPE.stubFor(
        post(REFUNDS)
            .willReturn(
                okJson(
                    """
                    {"id": "re_deposit", "object": "refund", "status": "succeeded",
                     "payment_intent": "pi_purchase", "currency": "eur"}
                    """)));
  }

  // The scheduler runs the job on the same clock; the step runs it at once.
  @When("the deposits of the passes that ended are settled")
  public void theDepositsAreSettled() {
    refundJob.settleDeposits();
  }

  @Then("the payment sandbox refunds {word} EUR of the deposit")
  public void thePaymentSandboxRefunds(String euros) {
    var cents = new BigDecimal(euros).movePointRight(2).longValueExact();
    CucumberSpringConfiguration.STRIPE.verify(
        1,
        postRequestedFor(urlPathEqualTo(REFUNDS))
            .withHeader("Idempotency-Key", equalTo(depositKey()))
            .withRequestBody(containing("payment_intent=pi_purchase"))
            .withRequestBody(containing("amount=" + cents)));
    assertThat(
            jdbc.queryForList(
                "select amount_cents from payment where kind = 'DEPOSIT_REFUND' and status = "
                    + "'SUCCEEDED'",
                Long.class))
        .containsExactly(cents);
  }

  @Then("the guest's deposit is refunded")
  public void theGuestsDepositIsRefunded() {
    assertThat(jdbc.queryForObject("select deposit_status from pass", String.class))
        .isEqualTo("REFUNDED");
  }

  @Then("the guest's deposit is withheld")
  public void theGuestsDepositIsWithheld() {
    assertThat(jdbc.queryForObject("select deposit_status from pass", String.class))
        .isEqualTo("WITHHELD");
  }

  @Then("no deposit is refunded")
  public void noDepositIsRefunded() {
    CucumberSpringConfiguration.STRIPE.verify(0, postRequestedFor(urlPathEqualTo(REFUNDS)));
    assertThat(
            jdbc.queryForObject(
                "select count(*) from payment where kind = 'DEPOSIT_REFUND'", Integer.class))
        .isZero();
  }
}
