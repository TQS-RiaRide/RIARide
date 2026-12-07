package com.riaride.acceptance;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

import io.cucumber.java.After;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import io.restassured.http.ContentType;
import io.restassured.response.Response;
import java.math.BigDecimal;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;

// Steps for RIA-121 (set the base pass prices). The hotel manager acts through the API with a token
// of their own, so the scenario's logged-in guest keeps theirs.
public class PassPriceSteps {

  private final ScenarioContext context;
  private final KeycloakTestUsers users;
  private final JdbcTemplate jdbc;

  public PassPriceSteps(ScenarioContext context, KeycloakTestUsers users, JdbcTemplate jdbc) {
    this.context = context;
    this.users = users;
    this.jdbc = jdbc;
  }

  // Puts the Flyway V4 seed back, so a changed price does not leak into later scenarios or other
  // integration tests sharing the PostgreSQL container.
  @After
  public void restoreSeededPrices() {
    jdbc.update("update pass_price set price_cents = 1000 where pass_type = 'ONE_DAY'");
    jdbc.update("update pass_price set price_cents = 2500 where pass_type = 'THREE_DAY'");
  }

  private static int cents(String euros) {
    return new BigDecimal(euros).movePointRight(2).intValueExact();
  }

  private String managerOf(String hotelName) {
    var hotelId =
        jdbc.queryForObject("select id::text from hotel where name = ?", String.class, hotelName);
    return users.logIn("Gestor " + hotelName, "HOTEL_MANAGER", hotelId);
  }

  private Response setPrice(String hotelName, String passType, String euros) {
    return given()
        .auth()
        .oauth2(managerOf(hotelName))
        .contentType(ContentType.JSON)
        .body(Map.of("priceCents", cents(euros)))
        .when()
        .put("/api/v1/pass-prices/{passType}", PassSteps.passType(passType));
  }

  @Given("the hotel manager of {string} has set the price of the {string} pass to {word} EUR")
  public void theHotelManagerHasSetThePrice(String hotelName, String passType, String euros) {
    setPrice(hotelName, passType, euros).then().statusCode(200);
  }

  @When("the hotel manager of {string} sets the price of the {string} pass to {word} EUR")
  public void theHotelManagerSetsThePrice(String hotelName, String passType, String euros) {
    context.setLastResponse(setPrice(hotelName, passType, euros));
  }

  @Then("the guest's pass keeps its price of {word} EUR")
  public void theGuestsPassKeepsItsPrice(String euros) {
    var pass =
        given()
            .auth()
            .oauth2(context.accessToken())
            .when()
            .get("/api/v1/passes/current")
            .then()
            .statusCode(200)
            .extract()
            .jsonPath();
    assertThat(pass.getInt("priceCents")).isEqualTo(cents(euros));
  }
}
