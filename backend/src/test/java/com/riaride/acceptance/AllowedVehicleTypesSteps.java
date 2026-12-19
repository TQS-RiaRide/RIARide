package com.riaride.acceptance;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import io.restassured.http.ContentType;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;

// Steps for RIA-3823 (E_SCOOTER and per-hotel allowed vehicle types, BR14).
public class AllowedVehicleTypesSteps {

  private final KeycloakTestUsers users;
  private final JdbcTemplate jdbc;
  private final ScenarioContext context;

  public AllowedVehicleTypesSteps(
      KeycloakTestUsers users, JdbcTemplate jdbc, ScenarioContext context) {
    this.users = users;
    this.jdbc = jdbc;
    this.context = context;
  }

  private String managerOf(String hotelName) {
    var hotelId = hotelId(hotelName);
    return users.logIn("Gestor " + hotelName, "HOTEL_MANAGER", hotelId);
  }

  private String hotelId(String hotelName) {
    return jdbc.queryForObject(
        "select id::text from hotel where name = ?", String.class, hotelName);
  }

  private static List<String> parseTypes(String types) {
    if (types == null || types.isBlank()) {
      return List.of();
    }
    return Arrays.stream(types.split(",")).map(String::trim).filter(s -> !s.isEmpty()).toList();
  }

  @Given("hub {string} also has an available e-scooter {string} with {int} % battery")
  public void hubAlsoHasAnAvailableEScooter(String hubName, String code, int batteryPct) {
    var hubId =
        jdbc.queryForObject("select id::text from hub where name = ?", String.class, hubName);
    jdbc.update(
        """
        insert into vehicle (id, code, type, status, hub_id, battery_pct)
        values (?, ?, 'E_SCOOTER', 'AVAILABLE', ?::uuid, ?)
        """,
        UUID.randomUUID(),
        code,
        hubId,
        batteryPct);
  }

  @Given("the guest has booked bike {string}")
  public void theGuestHasBookedBike(String code) {
    given()
        .auth()
        .oauth2(context.accessToken())
        .contentType(ContentType.JSON)
        .body(Map.of("vehicleCode", code))
        .when()
        .post("/api/v1/reservations")
        .then()
        .statusCode(201);
  }

  @Given("the hotel manager of {string} allows only vehicle types {string}")
  public void theHotelManagerAllowsOnlyVehicleTypes(String hotelName, String types) {
    given()
        .auth()
        .oauth2(managerOf(hotelName))
        .contentType(ContentType.JSON)
        .body(Map.of("allowedTypes", parseTypes(types)))
        .when()
        .put("/api/v1/usage-rules/hotels/{hotelId}", hotelId(hotelName))
        .then()
        .statusCode(200);
  }

  @When("the hotel manager of {string} tries to allow vehicle types {string}")
  public void theHotelManagerTriesToAllowVehicleTypes(String hotelName, String types) {
    context.setLastResponse(
        given()
            .auth()
            .oauth2(managerOf(hotelName))
            .contentType(ContentType.JSON)
            .body(Map.of("allowedTypes", parseTypes(types)))
            .when()
            .put("/api/v1/usage-rules/hotels/{hotelId}", hotelId(hotelName)));
  }

  @When("the hotel manager of {string} tries to change {string} allowed vehicle types to {string}")
  public void theHotelManagerTriesToChangeAnotherHotel(
      String managerHotel, String targetHotel, String types) {
    context.setLastResponse(
        given()
            .auth()
            .oauth2(managerOf(managerHotel))
            .contentType(ContentType.JSON)
            .body(Map.of("allowedTypes", parseTypes(types)))
            .when()
            .put("/api/v1/usage-rules/hotels/{hotelId}", hotelId(targetHotel)));
  }

  @When("the guest lists the vehicles of type {string} at hub {string}")
  public void theGuestListsTheVehiclesOfTypeAtHub(String type, String hubName) {
    var hubId =
        jdbc.queryForObject("select id::text from hub where name = ?", String.class, hubName);
    context.setLastResponse(
        given()
            .auth()
            .oauth2(context.accessToken())
            .queryParam("type", type)
            .when()
            .get("/api/v1/hubs/{hubId}/vehicles", hubId));
  }

  @Then("the listed vehicle codes are {string}")
  public void theListedVehicleCodesAre(String expected) {
    List<String> actual = context.lastResponse().jsonPath().getList("code", String.class);
    assertThat(actual).containsExactlyElementsOf(parseTypes(expected));
  }
}
