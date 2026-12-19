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
import java.util.List;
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

  // RIA-114: the ticket opened for the bike a guest has just returned is linked to the guest's pass
  // when it is opened, and its technician blames the guest for the damage when closing it.
  @Given("a technician attributes damage to bike {string} to the guest")
  public void aTechnicianAttributesDamageToTheGuest(String code) {
    theOperatorHasOpenedATicket(code, "Frame bent after the trip");
    theTicketIsAssignedToTechnician(code, "Bruno Costa");
    var closed =
        given()
            .auth()
            .oauth2(technician("Bruno Costa").accessToken())
            .contentType(ContentType.JSON)
            .body(Map.of("damageAttributedToGuest", true))
            .when()
            .post(CLOSE, ticketOf(code));
    assertThat(closed.statusCode()).as("close with damage attributed").isEqualTo(200);
    assertThat(closed.jsonPath().getBoolean("damageAttributedToGuest")).isTrue();
  }

  // --- When ----------------------------------------------------------------------------------

  @When("technician {string} closes the ticket for bike {string}")
  public void technicianClosesTheTicket(String name, String code) {
    closedAt = clock.instant().truncatedTo(ChronoUnit.MICROS);
    context.setLastResponse(close(name, code));
  }

  // RIA-1145: the resolution note, and the lists of open and closed tickets.

  @Given("technician {string} has closed the ticket for bike {string} with the note {string}")
  public void technicianHasClosedTheTicketWithTheNote(String name, String code, String note) {
    var closed = close(name, code, note);
    assertThat(closed.statusCode()).as("close with a note").isEqualTo(200);
  }

  @When("technician {string} closes the ticket for bike {string} with a note of {int} characters")
  public void technicianClosesTheTicketWithANoteOf(String name, String code, int length) {
    context.setLastResponse(close(name, code, "x".repeat(length)));
  }

  @When("technician {string} lists their open tickets")
  public void technicianListsOpenTickets(String name) {
    context.setLastResponse(list(technician(name).accessToken(), "/api/v1/tickets/assigned-to-me"));
  }

  @When("technician {string} lists their closed tickets")
  public void technicianListsClosedTickets(String name) {
    context.setLastResponse(
        list(technician(name).accessToken(), "/api/v1/tickets/assigned-to-me/closed"));
  }

  @When("the operator lists the closed tickets")
  public void theOperatorListsClosedTickets() {
    context.setLastResponse(list(operatorToken(), "/api/v1/tickets/closed"));
  }

  @Then("the listed ticket for bike {string} shows the hub {string}")
  public void theListedTicketShowsTheHub(String code, String hubName) {
    assertThat(listed(code)).containsEntry("hubName", hubName);
  }

  @Then("the listed ticket for bike {string} shows no hub")
  public void theListedTicketShowsNoHub(String code) {
    assertThat(listed(code)).containsEntry("hubName", null);
  }

  @Then("the listed ticket for bike {string} has the time it was closed and the note {string}")
  public void theListedTicketHasTheTimeAndTheNote(String code, String note) {
    assertListedAsClosed(code, note);
  }

  @Then("the listed ticket for bike {string} has the time it was closed and no note")
  public void theListedTicketHasTheTimeAndNoNote(String code) {
    assertListedAsClosed(code, null);
  }

  @Then("no ticket for bike {string} is listed")
  public void noTicketIsListed(String code) {
    assertThat(listedCodes()).doesNotContain(code);
  }

  @Then("the listed tickets are for bikes {string} and {string}, in that order")
  public void theListedTicketsAreFor(String first, String second) {
    assertThat(listedCodes()).containsSubsequence(first, second);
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
  KeycloakTestUsers.LoggedInUser technician(String name) {
    return technicians.computeIfAbsent(name, key -> users.logInUser(key, "TECHNICIAN", null));
  }

  // No note, so no body. The content type is JSON because the endpoint now reads an optional JSON
  // body (RIA-1145), and REST Assured would otherwise label a bodyless POST as a form.
  private Response close(String name, String code) {
    return given()
        .auth()
        .oauth2(technician(name).accessToken())
        .contentType(ContentType.JSON)
        .when()
        .post(CLOSE, ticketOf(code));
  }

  private Response close(String name, String code, String note) {
    return given()
        .auth()
        .oauth2(technician(name).accessToken())
        .contentType(ContentType.JSON)
        .body(Map.of("resolutionNote", note))
        .when()
        .post(CLOSE, ticketOf(code));
  }

  private static Response list(String token, String path) {
    return given().auth().oauth2(token).when().get(path);
  }

  private List<String> listedCodes() {
    return context.lastResponse().jsonPath().getList("vehicleCode", String.class);
  }

  private Map<String, Object> listed(String code) {
    List<Map<String, Object>> tickets = context.lastResponse().jsonPath().getList("$");
    return tickets.stream()
        .filter(ticket -> code.equals(ticket.get("vehicleCode")))
        .findFirst()
        .orElseThrow(() -> new AssertionError("No ticket listed for bike " + code));
  }

  private void assertListedAsClosed(String code, String note) {
    var ticket = listed(code);
    assertThat(ticket).containsEntry("status", "CLOSED").containsEntry("resolutionNote", note);
    assertThat(Instant.parse((String) ticket.get("resolvedAt"))).isEqualTo(storedResolvedAt(code));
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
