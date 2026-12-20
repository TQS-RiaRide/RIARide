package com.riaride.acceptance;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalManagementPort;
import org.springframework.boot.test.web.server.LocalServerPort;

// Step definitions for RIA-175 (observability: health, Prometheus port split, and problem traceId).
public class ObservabilitySteps {

  private static final String TRACE_ID = "[0-9a-f]{16}([0-9a-f]{16})?";

  @LocalServerPort private int port;

  @LocalManagementPort private int managementPort;

  @Autowired private ScenarioContext scenario;

  @When("an unauthenticated client checks the public health endpoint")
  public void checkPublicHealth() {
    scenario.setLastResponse(given().port(port).when().get("/actuator/health"));
  }

  @Then("the health response contains only the status {string}")
  public void healthResponseContainsOnlyStatus(String status) {
    assertThat(scenario.lastResponse().getBody().asString())
        .isEqualTo("{\"status\":\"" + status + "\"}");
  }

  @When("an unauthenticated client requests Prometheus metrics on the public port")
  public void requestPrometheusOnPublicPort() {
    scenario.setLastResponse(given().port(port).when().get("/actuator/prometheus"));
  }

  @When("an unauthenticated client requests Prometheus metrics on the management port")
  public void requestPrometheusOnManagementPort() {
    scenario.setLastResponse(given().port(managementPort).when().get("/actuator/prometheus"));
  }

  @Then("the Prometheus response exposes {string} metrics")
  public void prometheusResponseExposesMetrics(String prefix) {
    assertThat(scenario.lastResponse().getBody().asString()).contains(prefix);
  }

  @When("an unauthenticated client calls {string}")
  public void unauthenticatedClientCalls(String path) {
    scenario.setLastResponse(given().port(port).when().get(path));
  }

  @Then("the problem detail carries a valid traceId")
  public void problemDetailCarriesValidTraceId() {
    String traceId = scenario.lastResponse().jsonPath().getString("traceId");
    assertThat(traceId).matches(TRACE_ID);
  }
}
