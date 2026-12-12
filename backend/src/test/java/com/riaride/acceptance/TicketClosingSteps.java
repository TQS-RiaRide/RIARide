package com.riaride.acceptance;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

import com.riaride.TestClock;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import io.restassured.http.ContentType;
import io.restassured.response.Response;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;

// Steps for RIA-94 (close a ticket). Technicians and the operator are real Keycloak users
// (KeycloakTestUsers), and every request goes through the API with REST Assured: the ticket is
// opened with POST /api/v1/tickets (RIA-92), assigned with PUT /api/v1/tickets/{id}/technician
// (RIA-93) and closed with POST /api/v1/tickets/{id}/close. The bike comes from FleetSteps, its
// state is checked by VehicleRegistrationSteps, and MaintenanceSteps removes the tickets around
// each scenario.
public class TicketClosingSteps {

  private static final String CLOSE = "/api/v1/tickets/{id}/close";

  // Between a close made in a Given step and the request of the scenario, so that the first
  // resolution time and the time of the second close differ.
  private static final Duration BETWEEN_CLOSES = Duration.ofHours(1);

  private final ScenarioContext context;
  private final JdbcTemplate jdbc;
  private final KeycloakTestUsers users;
  private final TestClock clock;

  private final Map<String, KeycloakTestUsers.LoggedInUser> technicians = new HashMap<>();

  private String operatorToken;
  private Instant closedAt;
  private Instant firstResolvedAt;

  public TicketClosingSteps(
      ScenarioContext context, JdbcTemplate jdbc, KeycloakTestUsers users, TestClock clock) {
    this.context = context;
    this.jdbc = jdbc;
    this.users = users;
    this.clock = clock;
  }

  // --- Given ---------------------------------------------------------------------------------

  @Given("the technicians {string} and {string} have accounts with the technician role")
  public void theTechniciansHaveAccounts(String first, String second) {
    technician(first);
    technician(second);
  }

  // Used by RIA-95, whose scenario needs one technician.
  @Given("the technician {string} has an account with the technician role")
  public void theTechnicianHasAnAccount(String name) {
    technician(name);
  }

  @Given("the operator has opened a ticket for bike {string} with the fault {string}")
  public void theOperatorHasOpenedATicket(String code, String fault) {
    var opened =
        given()
            .auth()
            .oauth2(operatorToken())
            .contentType(ContentType.JSON)
            .body(Map.of("vehicleCode", code, "description", fault))
            .when()
            .post("/api/v1/tickets");
    assertThat(opened.statusCode()).as("ticket opened").isEqualTo(201);
  }

  @Given("the ticket for bike {string} is assigned to technician {string}")
  public void theTicketIsAssignedToTechnician(String code, String name) {
    var assigned =
        given()
            .auth()
            .oauth2(operatorToken())
            .contentType(ContentType.JSON)
            .body(Map.of("technicianId", technician(name).id()))
            .when()
            .put("/api/v1/tickets/{id}/technician", ticketOf(code));
    assertThat(assigned.statusCode()).as("ticket assigned").isEqualTo(200);
  }

  // Closed through the API, then an hour passes, so the scenario's request happens later.
  @Given("technician {string} has closed the ticket for bike {string}")
  public void technicianHasClosedTheTicket(String name, String code) {
    var closed = close(name, code);
    assertThat(closed.statusCode()).as("first close").isEqualTo(200);
    firstResolvedAt = storedResolvedAt(code);
    clock.advance(BETWEEN_CLOSES);
  }

  // --- When ----------------------------------------------------------------------------------

  @When("technician {string} closes the ticket for bike {string}")
  public void technicianClosesTheTicket(String name, String code) {
    closedAt = clock.instant().truncatedTo(ChronoUnit.MICROS);
    context.setLastResponse(close(name, code));
  }

  // --- Then ----------------------------------------------------------------------------------

  @Then("the ticket for bike {string} is closed, with the time it was resolved")
  public void theTicketIsClosedWithTheTimeItWasResolved(String code) {
    assertThat(storedStatus(code)).isEqualTo("CLOSED");
    assertThat(storedResolvedAt(code)).isEqualTo(closedAt);
    assertThat(Instant.parse(context.lastResponse().jsonPath().getString("resolvedAt")))
        .isEqualTo(closedAt);
  }

  @Then("the ticket for bike {string} is open")
  public void theTicketIsOpen(String code) {
    assertThat(storedStatus(code)).isEqualTo("OPEN");
    assertThat(storedResolvedAt(code)).isNull();
  }

  @Then("the ticket for bike {string} keeps the time it was first resolved")
  public void theTicketKeepsTheTimeItWasFirstResolved(String code) {
    assertThat(storedStatus(code)).isEqualTo("CLOSED");
    assertThat(storedResolvedAt(code)).isEqualTo(firstResolvedAt).isNotEqualTo(closedAt);
  }

  // --- Helpers -------------------------------------------------------------------------------

  private String operatorToken() {
    if (operatorToken == null) {
      operatorToken = users.logIn("Rui Operador", "OPERATOR", null);
    }
    return operatorToken;
  }

  // The technician with this name, created and logged in the first time the scenario names them.
  private KeycloakTestUsers.LoggedInUser technician(String name) {
    return technicians.computeIfAbsent(name, key -> users.logInUser(key, "TECHNICIAN", null));
  }

  private Response close(String name, String code) {
    return given().auth().oauth2(technician(name).accessToken()).when().post(CLOSE, ticketOf(code));
  }

  // The scenarios open one ticket per bike.
  private UUID ticketOf(String code) {
    return jdbc.queryForObject(
        """
        select t.id from maintenance_ticket t join vehicle v on v.id = t.vehicle_id
        where v.code = ?
        """,
        UUID.class,
        code);
  }

  private String storedStatus(String code) {
    return jdbc.queryForObject(
        "select status from maintenance_ticket where id = ?", String.class, ticketOf(code));
  }

  private Instant storedResolvedAt(String code) {
    var resolvedAt =
        jdbc.queryForObject(
            "select resolved_at from maintenance_ticket where id = ?",
            Timestamp.class,
            ticketOf(code));
    return resolvedAt == null ? null : resolvedAt.toInstant();
  }
}
