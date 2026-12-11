package com.riaride.acceptance;

import static com.riaride.acceptance.PassSteps.passType;
import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import io.restassured.response.Response;
import java.math.BigDecimal;
import java.time.Duration;

// Steps for RIA-118 (see trips and costs): the guest's trips page reads GET /api/v1/trips, newest
// first, with each ended trip's overtime (RIA-88). The overtime is charged after the trip ends, on
// another thread, so the list is read again until the charge shows.
public class TripHistorySteps {

  private static final Duration CHARGE_LAG = Duration.ofSeconds(5);

  private final ScenarioContext context;

  public TripHistorySteps(ScenarioContext context) {
    this.context = context;
  }

  private static Response trips(String token) {
    return given().auth().oauth2(token).when().get("/api/v1/trips");
  }

  @When("the guest lists their trips")
  public void theGuestListsTheirTrips() {
    context.setLastResponse(trips(context.accessToken()));
  }

  // Bug RIA-1140: the trips page also lists the guest's passes, closed ones included.
  @When("the guest lists their passes")
  public void theGuestListsTheirPasses() {
    context.setLastResponse(
        given().auth().oauth2(context.accessToken()).when().get("/api/v1/passes"));
  }

  @Then(
      "the guest sees a closed {string} pass with a deposit of {word} EUR, {word} EUR of it"
          + " refunded")
  public void theGuestSeesAClosedPass(String type, String deposit, String refunded) {
    var list = context.lastResponse().jsonPath();
    assertThat(list.getList("$")).hasSize(1);
    assertThat(list.getString("[0].passType")).isEqualTo(passType(type));
    assertThat(list.getString("[0].status")).isEqualTo("CLOSED");
    assertThat(list.getInt("[0].depositCents")).isEqualTo(cents(deposit));
    assertThat(list.getString("[0].depositStatus")).isEqualTo("REFUNDED");
    assertThat(list.getInt("[0].depositRefundedCents")).isEqualTo(cents(refunded));
  }

  private static int cents(String euros) {
    return new BigDecimal(euros).movePointRight(2).intValueExact();
  }

  @Then(
      "the guest sees {int} trips, the newest with bike {string} and {int} blocks of overtime,"
          + " {word} EUR, charged")
  public void theGuestSeesTripsTheNewestWithOvertime(
      int trips, String code, int blocks, String euros) {
    // Awaitility polls on its own thread, where the scenario-scoped context is not available.
    var token = context.accessToken();
    await()
        .atMost(CHARGE_LAG)
        .until(() -> "CHARGED".equals(trips(token).jsonPath().getString("[0].overtime.status")));
    context.setLastResponse(trips(token));
    var list = context.lastResponse().jsonPath();
    assertThat(list.getList("$")).hasSize(trips);
    assertThat(list.getString("[0].vehicleCode")).isEqualTo(code);
    assertThat(list.getString("[0].status")).isEqualTo("ENDED");
    assertThat(list.getInt("[0].overtime.blocks")).isEqualTo(blocks);
    assertThat(list.getInt("[0].overtime.amountCents"))
        .isEqualTo(cents(euros));
    assertThat(list.getString("[0].overtime.status")).isEqualTo("CHARGED");
  }

  @Then("the trip with bike {string} has no overtime")
  public void theTripWithBikeHasNoOvertime(String code) {
    var list = context.lastResponse().jsonPath();
    var prefix = "find { it.vehicleCode == '" + code + "' }";
    assertThat(list.getString(prefix + ".status")).isEqualTo("ENDED");
    assertThat(list.getInt(prefix + ".overtime.blocks")).isZero();
    assertThat(list.getString(prefix + ".overtime.status")).isEqualTo("NONE");
  }
}
