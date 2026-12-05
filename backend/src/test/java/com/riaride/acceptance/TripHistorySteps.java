package com.riaride.acceptance;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import java.math.BigDecimal;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

// Steps for RIA-118 (view trips and charges): the guest's history as the dashboard reads it from
// the API.
public class TripHistorySteps {

  private final ScenarioContext context;

  public TripHistorySteps(ScenarioContext context) {
    this.context = context;
  }

  private List<Map<String, Object>> trips() {
    return context.lastResponse().jsonPath().getList("$");
  }

  private Map<String, Object> tripWithBike(String code) {
    var matches = trips().stream().filter(trip -> code.equals(trip.get("vehicleCode"))).toList();
    assertThat(matches).as("trips with bike %s", code).hasSize(1);
    return matches.getFirst();
  }

  @When("the guest opens their trip history")
  public void theGuestOpensTheirTripHistory() {
    context.setLastResponse(
        given().auth().oauth2(context.accessToken()).when().get("/api/v1/trips"));
  }

  @Then("the history lists the trips with bikes {string} in that order")
  public void theHistoryListsTheTripsWithBikes(String codes) {
    assertThat(trips())
        .extracting(trip -> trip.get("vehicleCode"))
        .containsExactlyElementsOf(Arrays.asList(codes.split(",\\s*")));
  }

  @Then("the history is empty")
  public void theHistoryIsEmpty() {
    assertThat(trips()).isEmpty();
  }

  @Then("the trip with bike {string} shows {int} blocks of 15 minutes of overtime, {word} EUR")
  public void theTripShowsOvertime(String code, int blocks, String amount) {
    @SuppressWarnings("unchecked")
    var overtime = (Map<String, Object>) tripWithBike(code).get("overtime");
    assertThat(overtime).as("overtime of the trip with bike %s", code).isNotNull();
    assertThat(((Number) overtime.get("blocks")).longValue()).isEqualTo(blocks);
    assertThat(((Number) overtime.get("amountCents")).longValue())
        .isEqualTo(new BigDecimal(amount).movePointRight(2).longValueExact());
  }

  // A trip that ended within its maximum duration.
  @Then("the trip with bike {string} shows no overtime")
  public void theTripShowsNoOvertime(String code) {
    @SuppressWarnings("unchecked")
    var overtime = (Map<String, Object>) tripWithBike(code).get("overtime");
    assertThat(overtime).as("overtime of the trip with bike %s", code).isNotNull();
    assertThat(((Number) overtime.get("blocks")).longValue()).isZero();
    assertThat(((Number) overtime.get("amountCents")).longValue()).isZero();
    assertThat(overtime.get("status")).isEqualTo("NONE");
  }

  // Overtime is worked out once the trip ends (RIA-88).
  @Then("the trip with bike {string} has no overtime yet")
  public void theTripHasNoOvertimeYet(String code) {
    assertThat(tripWithBike(code).get("overtime")).isNull();
  }
}
