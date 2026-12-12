package com.riaride.acceptance;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.riaride.TestClock;
import com.riaride.TestMosquitto;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import io.restassured.response.Response;
import java.math.BigDecimal;
import java.time.Duration;
import java.util.Objects;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;

// Steps for RIA-123 (technical metrics). The metrics registry is shared by every scenario.
public class TechMetricsSteps {

  // The telemetry lag bound of RIA-58.
  private static final Duration TELEMETRY_LAG = Duration.ofSeconds(5);

  private final ScenarioContext context;
  private final JdbcTemplate jdbc;
  private final TestClock clock;
  private final PassSteps passSteps;
  private long serverErrorsBefore;

  public TechMetricsSteps(
      ScenarioContext context, JdbcTemplate jdbc, TestClock clock, PassSteps passSteps) {
    this.context = context;
    this.jdbc = jdbc;
    this.clock = clock;
    this.passSteps = passSteps;
  }

  private Response technicalMetrics() {
    return given().auth().oauth2(context.accessToken()).when().get("/api/v1/tech-metrics");
  }

  // Returns once the platform has stored the reading, as the other telemetry steps do.
  @Given(
      "telemetry reports that bike {string} has {int} % battery, emitted {int} seconds before it is"
          + " received")
  public void telemetryReportsAnOlderReading(String code, int batteryPct, int seconds) {
    var hubId = jdbc.queryForObject("select hub_id from vehicle where code = ?", UUID.class, code);
    TestMosquitto.publishTelemetry(
        code,
        batteryPct,
        Objects.toString(hubId, null),
        "LOCKED",
        clock.instant().minusSeconds(seconds));
    await()
        .atMost(TELEMETRY_LAG)
        .until(() ->
            Integer.valueOf(batteryPct)
                .equals(
                    jdbc.queryForObject(
                        "select battery_pct from vehicle where code = ?", Integer.class, code)));
  }

  @Given("the manager has read the number of server errors in the technical metrics")
  public void theManagerHasReadTheNumberOfServerErrors() {
    serverErrorsBefore =
        technicalMetrics().then().statusCode(200).extract().path("serverErrors")
                instanceof Number count
            ? count.longValue()
            : -1;
    assertThat(serverErrorsBefore).isNotNegative();
  }

  // Another user's request, so the manager stays logged in afterwards.
  @Given("a guest's pass purchase has been answered with status {int}")
  public void aPassPurchaseHasBeenAnswered(int status) {
    final var managerToken = context.accessToken();
    passSteps.aGuestWithAnActiveStayIsLoggedIn("Rita Almeida", "Marés Centro");
    passSteps.theGuestBuysAPass("1-day");
    assertThat(context.lastResponse().statusCode()).isEqualTo(status);
    context.setAccessToken(managerToken);
  }

  @When("the manager opens the technical metrics")
  public void theManagerOpensTheTechnicalMetrics() {
    context.setLastResponse(technicalMetrics());
  }

  @When("the user opens the technical metrics")
  public void theUserOpensTheTechnicalMetrics() {
    context.setLastResponse(technicalMetrics());
  }

  private BigDecimal metric(String field) {
    var value = context.lastResponse().jsonPath().getString(field);
    assertThat(value).as(field).isNotNull();
    return new BigDecimal(value);
  }

  @Then("the technical metrics show the API latency and the error rate")
  public void theTechnicalMetricsShowLatencyAndErrorRate() {
    assertThat(metric("apiP95Ms")).isNotNegative();
    assertThat(metric("errorRatePct")).isNotNegative();
  }

  @Then("the technical metrics show a telemetry lag of {int} seconds")
  public void theTechnicalMetricsShowATelemetryLag(int seconds) {
    assertThat(metric("telemetryLagSeconds")).isEqualByComparingTo(BigDecimal.valueOf(seconds));
  }

  @Then("the technical metrics count one more server error than before")
  public void theTechnicalMetricsCountOneMoreServerError() {
    assertThat(metric("serverErrors"))
        .isEqualByComparingTo(BigDecimal.valueOf(serverErrorsBefore + 1));
  }
}
