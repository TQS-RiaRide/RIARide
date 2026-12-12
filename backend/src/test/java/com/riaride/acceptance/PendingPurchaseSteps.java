package com.riaride.acceptance;

import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static org.assertj.core.api.Assertions.assertThat;

import com.riaride.passes.internal.application.StalePurchaseReconciliationJob;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;

// Steps for RIA-174 (settle pass purchases left pending). The purchase is left pending as a
// backend that stopped between the charge and its record leaves it, with its age set in the
// database, whose time the job measures it with; the payment sandbox answers the job's lookup.
public class PendingPurchaseSteps {

  private static final String SEARCH = "/v1/payment_intents/search";
  private static final String LIST = "/v1/payment_intents";

  private final JdbcTemplate jdbc;
  private final StalePurchaseReconciliationJob job;

  private UUID passId;

  public PendingPurchaseSteps(JdbcTemplate jdbc, StalePurchaseReconciliationJob job) {
    this.jdbc = jdbc;
    this.job = job;
  }

  @Given("the guest's {string} pass purchase was left pending {int} minutes ago")
  public void thePurchaseWasLeftPending(String passType, int minutes) {
    passId = UUID.randomUUID();
    jdbc.update(
        """
        insert into pass (id, guest_id, pass_type, status, price_cents, deposit_cents,
          deposit_status, stay_ends_at, created_at)
        select ?, g.id, p.pass_type, 'PENDING', p.price_cents, p.deposit_cents, 'HELD',
               (s.check_out + 1)::timestamp at time zone 'Europe/Lisbon',
               now() - make_interval(mins => ?)
        from pass_price p, guest g join stay s on s.id = g.stay_id
        where p.pass_type = ?
        """,
        passId,
        minutes,
        PassSteps.passType(passType));
  }

  @Given("the payment sandbox shows a successful payment for that purchase")
  public void theSandboxShowsASuccessfulPayment() {
    searchAnswers(
        """
        {"id": "pi_left_pending", "object": "payment_intent", "status": "succeeded",
         "currency": "eur", "customer": "cus_guest", "payment_method": "pm_saved_card"}
        """);
  }

  @Given("the payment sandbox shows no payment for that purchase")
  public void theSandboxShowsNoPayment() {
    searchAnswers();
    // An empty search is checked against the list of recent payment intents (review of #192).
    CucumberSpringConfiguration.STRIPE.stubFor(
        get(urlPathEqualTo(LIST))
            .willReturn(
                okJson(
                    """
                    {"object": "list", "url": "/v1/payment_intents", "has_more": false,
                     "data": []}
                    """)));
  }

  @Given("the payment sandbox shows a payment still processing for that purchase")
  public void theSandboxShowsAPaymentStillProcessing() {
    searchAnswers(
        """
        {"id": "pi_left_pending", "object": "payment_intent", "status": "processing",
         "currency": "eur", "customer": "cus_guest", "payment_method": "pm_saved_card"}
        """);
  }

  // Stripe's search for payment intents, answering only for this purchase's reference.
  private void searchAnswers(String... intents) {
    CucumberSpringConfiguration.STRIPE.stubFor(
        get(urlPathEqualTo(SEARCH))
            .withQueryParam("query", equalTo("metadata['reference']:'pass-" + passId + "'"))
            .willReturn(
                okJson(
                    """
                    {"object": "search_result", "url": "/v1/payment_intents/search",
                     "has_more": false, "data": [%s]}
                    """
                        .formatted(String.join(", ", intents)))));
  }

  @When("the pending purchases are settled")
  public void thePendingPurchasesAreSettled() {
    job.reconcile();
  }

  @Then("the payment of that purchase is recorded")
  public void thePaymentIsRecorded() {
    var payment =
        jdbc.queryForMap(
            """
            select p.kind, p.status, p.provider_ref, p.amount_cents,
                   s.price_cents + s.deposit_cents as total
            from payment p join pass s on s.id = p.pass_id
            where p.pass_id = ?
            """,
            passId);
    assertThat(payment.get("kind")).isEqualTo("PURCHASE");
    assertThat(payment.get("status")).isEqualTo("SUCCEEDED");
    assertThat(payment.get("provider_ref")).isEqualTo("pi_left_pending");
    assertThat(((Number) payment.get("amount_cents")).longValue())
        .isEqualTo(((Number) payment.get("total")).longValue());
  }

  @Then("the guest's pass purchase is still pending")
  public void thePurchaseIsStillPending() {
    var status = jdbc.queryForObject("select status from pass where id = ?", String.class, passId);
    assertThat(status).isEqualTo("PENDING");
    var payments =
        jdbc.queryForObject(
            "select count(*) from payment where pass_id = ?", Integer.class, passId);
    assertThat(payments).isZero();
  }

  @Then("the payment sandbox was not asked about it")
  public void theSandboxWasNotAsked() {
    CucumberSpringConfiguration.STRIPE.verify(0, getRequestedFor(urlPathEqualTo(SEARCH)));
  }
}
