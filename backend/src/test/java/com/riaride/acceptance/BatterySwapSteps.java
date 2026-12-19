package com.riaride.acceptance;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

import com.riaride.TestClock;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import io.restassured.http.ContentType;
import io.restassured.response.Response;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;

// Steps for RIA-3822 (record a battery swap from a battery maintenance ticket). Every action goes
// through the HTTP API with real Keycloak tokens, reusing the hub/bike/technician steps from
// FleetSteps and TicketClosingSteps.
public class BatterySwapSteps {

  private static final String SWAP = "/api/v1/tickets/{id}/battery-swap";

  private final ScenarioContext context;
  private final JdbcTemplate jdbc;
  private final KeycloakTestUsers users;
  private final TestClock clock;
  private final TicketClosingSteps ticketClosing;

  private String operatorToken;
  private Instant swappedAt;

  public BatterySwapSteps(
      ScenarioContext context,
      JdbcTemplate jdbc,
      KeycloakTestUsers users,
      TestClock clock,
      TicketClosingSteps ticketClosing) {
    this.context = context;
    this.jdbc = jdbc;
    this.users = users;
    this.clock = clock;
    this.ticketClosing = ticketClosing;
  }

  @Given("the operator has opened a battery ticket for bike {string} with the fault {string}")
  public void theOperatorHasOpenedABatteryTicket(String code, String fault) {
    var opened =
        given()
            .auth()
            .oauth2(operatorToken())
            .contentType(ContentType.JSON)
            .body(Map.of("vehicleCode", code, "description", fault, "faultCode", "BATTERY"))
            .when()
            .post("/api/v1/tickets");
    assertThat(opened.statusCode()).as("battery ticket opened").isEqualTo(201);
    assertThat(opened.jsonPath().getString("faultCode")).isEqualTo("BATTERY");
  }

  @Given("technician {string} has recorded a battery swap for bike {string}")
  public void technicianHasRecordedABatterySwap(String name, String code) {
    var response = swapBattery(name, code, null);
    assertThat(response.statusCode()).as("first battery swap").isEqualTo(200);
    clock.advance(Duration.ofHours(1));
  }

  @When("technician {string} records a battery swap for bike {string}")
  public void technicianRecordsABatterySwap(String name, String code) {
    swappedAt = clock.instant().truncatedTo(ChronoUnit.MICROS);
    context.setLastResponse(swapBattery(name, code, null));
  }

  @When("technician {string} records a battery swap for bike {string} with the note {string}")
  public void technicianRecordsABatterySwapWithNote(String name, String code, String note) {
    swappedAt = clock.instant().truncatedTo(ChronoUnit.MICROS);
    context.setLastResponse(swapBattery(name, code, note));
  }

  @When(
      "technician {string} records a battery swap for bike {string}"
          + " with a note of {int} characters")
  public void technicianRecordsABatterySwapWithLongNote(String name, String code, int length) {
    context.setLastResponse(swapBattery(name, code, "x".repeat(length)));
  }

  @Then("the ticket for bike {string} is closed as a battery swap")
  public void theTicketIsClosedAsABatterySwap(String code) {
    assertClosedBatterySwap(code, null);
  }

  @Then("the ticket for bike {string} is closed as a battery swap with the note {string}")
  public void theTicketIsClosedAsABatterySwapWithNote(String code, String note) {
    assertClosedBatterySwap(code, note);
  }

  @Then("bike {string} has {int} % battery")
  public void bikeHasBattery(String code, int expectedPercent) {
    var stored =
        jdbc.queryForObject("select battery_pct from vehicle where code = ?", Integer.class, code);
    assertThat(stored).isEqualTo(expectedPercent);
  }

  private void assertClosedBatterySwap(String code, String expectedNote) {
    var response = context.lastResponse();
    assertThat(response.jsonPath().getString("status")).isEqualTo("CLOSED");
    assertThat(response.jsonPath().getBoolean("batterySwapped")).isTrue();
    assertThat(response.jsonPath().getString("faultCode")).isEqualTo("BATTERY");
    assertThat(response.jsonPath().getString("resolutionNote")).isEqualTo(expectedNote);
    assertThat(Instant.parse(response.jsonPath().getString("resolvedAt"))).isEqualTo(swappedAt);
    var swapped =
        jdbc.queryForObject(
            "select battery_swapped from maintenance_ticket where id = ?",
            Boolean.class,
            batteryOrOnlyTicketOf(code));
    assertThat(swapped).isTrue();
  }

  private Response swapBattery(String name, String code, String note) {
    var request =
        given().auth().oauth2(technician(name).accessToken()).contentType(ContentType.JSON);
    if (note != null) {
      request = request.body(Map.of("resolutionNote", note));
    }
    return request.when().post(SWAP, batteryOrOnlyTicketOf(code));
  }

  private String operatorToken() {
    if (operatorToken == null) {
      operatorToken = users.logIn("Rui Operador", "OPERATOR", null);
    }
    return operatorToken;
  }

  private KeycloakTestUsers.LoggedInUser technician(String name) {
    return ticketClosing.technician(name);
  }

  // Prefers the battery ticket when a scenario opened a second, non-battery ticket on the same
  // bike.
  private UUID batteryOrOnlyTicketOf(String code) {
    var ids =
        jdbc.queryForList(
            """
            select t.id from maintenance_ticket t join vehicle v on v.id = t.vehicle_id
            where v.code = ?
            order by (t.fault_code = 'BATTERY') desc nulls last, t.opened_at asc
            """,
            UUID.class,
            code);
    assertThat(ids).as("ticket for bike %s", code).isNotEmpty();
    return ids.getFirst();
  }
}
