package com.riaride.acceptance;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

import com.riaride.TestClock;
import com.riaride.TestKeycloak;
import io.cucumber.java.After;
import io.cucumber.java.Before;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import io.restassured.http.ContentType;
import io.restassured.response.Response;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;

// Steps for RIA-93 (assign a ticket to a technician). Technicians, operators and admins are real
// Keycloak users (KeycloakTestUsers), and every request goes through the API with REST Assured:
// the ticket is opened with POST /api/v1/tickets (RIA-92), assigned with
// PUT /api/v1/tickets/{id}/technician and listed with GET /api/v1/tickets/assigned-to-me. Only the
// tickets of the listing scenario, which need given deadlines, are inserted with SQL. The bike
// comes from FleetSteps; MaintenanceSteps removes the tickets around each scenario.
public class TicketAssignmentSteps {

  private static final String ASSIGN = "/api/v1/tickets/{id}/technician";
  private static final String ASSIGNED_TO_ME = "/api/v1/tickets/assigned-to-me";

  // Between an assignment made in a Given step and the request of the scenario, so that the
  // time of the first assignment and the time of the request differ.
  private static final Duration BETWEEN_ASSIGNMENTS = Duration.ofHours(1);

  private final ScenarioContext context;
  private final JdbcTemplate jdbc;
  private final KeycloakTestUsers users;
  private final TestClock clock;

  private final Map<String, KeycloakTestUsers.LoggedInUser> technicians = new HashMap<>();
  // The tickets of the listing scenario, by technician and then by deadline ("10:00").
  private final Map<String, Map<String, UUID>> ticketsByDeadline = new HashMap<>();

  private String operatorToken;
  private String adminToken;
  private UUID ticketId;
  private Map<String, Object> ticketBefore;
  private Instant firstAssignedAt;
  // A user named only as "that user": not a technician, or disabled.
  private String thatUserId;
  // The technician of "they list the tickets assigned to them".
  private String they;
  private boolean identityProviderDisabled;

  public TicketAssignmentSteps(
      ScenarioContext context, JdbcTemplate jdbc, KeycloakTestUsers users, TestClock clock) {
    this.context = context;
    this.jdbc = jdbc;
    this.users = users;
    this.clock = clock;
  }

  @Before
  public void countTechnicianChecksFromZero() {
    TechnicianDirectoryCalls.reset();
  }

  // The backend's service client is enabled again even if the scenario failed, or every later
  // sign-up and assignment would get 503.
  @After
  public void bringTheIdentityProviderBack() {
    if (identityProviderDisabled) {
      setBackendClientEnabled(true);
      identityProviderDisabled = false;
    }
  }

  // --- Given ---------------------------------------------------------------------------------

  @Given("an open ticket for bike {string} that is assigned to nobody")
  public void anOpenTicketAssignedToNobody(String code) {
    var opened =
        given()
            .auth()
            .oauth2(operatorToken())
            .contentType(ContentType.JSON)
            .body(Map.of("vehicleCode", code, "description", "Rear brake does not work"))
            .when()
            .post("/api/v1/tickets");
    assertThat(opened.statusCode()).as("ticket opened").isEqualTo(201);
    ticketId = UUID.fromString(opened.jsonPath().getString("id"));
    ticketBefore = storedTicket();
  }

  @Given("a user {string} with the technician role")
  public void aUserWithTheTechnicianRole(String name) {
    technician(name);
  }

  // Assigned through the API, then an hour passes, so the scenario's request happens later.
  @Given("an open ticket for bike {string} assigned to technician {string}")
  public void anOpenTicketAssignedToTechnician(String code, String name) {
    anOpenTicketAssignedToNobody(code);
    var assigned = assign(operatorToken(), ticketId, Map.of("technicianId", technician(name).id()));
    assertThat(assigned.statusCode()).as("first assignment").isEqualTo(200);
    firstAssignedAt = clock.instant();
    clock.advance(BETWEEN_ASSIGNMENTS);
    ticketBefore = storedTicket();
  }

  @Given("a user with the operator role and no technician role")
  public void aUserWithTheOperatorRoleAndNoTechnicianRole() {
    thatUserId = users.createUser("Sofia Ramos", "OPERATOR");
  }

  @Given("a user with the technician role whose account is disabled")
  public void aUserWithTheTechnicianRoleWhoseAccountIsDisabled() {
    thatUserId = users.createUser("Hugo Pires", "TECHNICIAN");
    users.disable(thatUserId);
  }

  @Given("a technician with no ticket assigned")
  public void aTechnicianWithNoTicketAssigned() {
    they = "Elsa Nunes";
    technician(they);
  }

  // Keycloak stays up: the step disables the backend's service client for the Keycloak Admin API,
  // so Keycloak refuses its token request with an HTTP error and the technician cannot be checked.
  // Users still log in through other clients, and tokens are still validated against the realm's
  // keys. A Keycloak that cannot be reached at all (connection refused) is covered by
  // KeycloakTechnicianDirectoryIT.shouldReportUnavailableWhenKeycloakCannotBeReached.
  @Given("the identity provider cannot be reached")
  public void theIdentityProviderCannotBeReached() {
    identityProviderDisabled = true;
    setBackendClientEnabled(false);
  }

  // Deadlines are tomorrow at the given time in Vila Ria; the tickets are for bike EB-501.
  @Given("technician {string} has two open tickets, due at {string} and at {string}")
  public void technicianHasTwoOpenTickets(String name, String firstDue, String secondDue) {
    var technicianId = technician(name).id();
    for (var due : new String[] {firstDue, secondDue}) {
      ticketsOf(name).put(due, insertOpenTicket(technicianId, due));
    }
  }

  @Given("technician {string} has one open ticket")
  public void technicianHasOneOpenTicket(String name) {
    ticketsOf(name).put("11:00", insertOpenTicket(technician(name).id(), "11:00"));
  }

  @Given("one open ticket is assigned to nobody")
  public void oneOpenTicketIsAssignedToNobody() {
    insertOpenTicket(null, "09:00");
  }

  // Assigned and then closed by that technician through the API (RIA-94).
  @Given("a ticket that is no longer open")
  public void aTicketThatIsNoLongerOpen() {
    anOpenTicketAssignedToTechnician("EB-501", "Bruno Costa");
    var closed =
        given()
            .auth()
            .oauth2(technician("Bruno Costa").accessToken())
            .contentType(ContentType.JSON)
            .when()
            .post("/api/v1/tickets/{id}/close", ticketId);
    assertThat(closed.statusCode()).as("ticket closed").isEqualTo(200);
    ticketBefore = storedTicket();
  }

  // --- When ----------------------------------------------------------------------------------

  @When("an operator assigns the ticket to {string}")
  public void anOperatorAssignsTheTicketTo(String name) {
    context.setLastResponse(
        assign(operatorToken(), ticketId, Map.of("technicianId", technician(name).id())));
  }

  @When("an operator assigns the ticket to {string} again")
  public void anOperatorAssignsTheTicketToAgain(String name) {
    anOperatorAssignsTheTicketTo(name);
  }

  @When("an operator reassigns it to {string}")
  public void anOperatorReassignsItTo(String name) {
    anOperatorAssignsTheTicketTo(name);
    assertThat(context.lastResponse().statusCode()).as("reassignment").isEqualTo(200);
  }

  @When("an operator assigns it to a technician")
  public void anOperatorAssignsItToATechnician() {
    anOperatorAssignsTheTicketTo("Carla Dias");
  }

  @When("an admin assigns the ticket to {string}")
  public void anAdminAssignsTheTicketTo(String name) {
    if (adminToken == null) {
      adminToken = users.logIn("Teresa Lima", "ADMIN", null);
    }
    context.setLastResponse(
        assign(adminToken, ticketId, Map.of("technicianId", technician(name).id())));
  }

  @When("an operator assigns the ticket to that user")
  public void anOperatorAssignsTheTicketToThatUser() {
    context.setLastResponse(assign(operatorToken(), ticketId, Map.of("technicianId", thatUserId)));
  }

  @When("an operator assigns the ticket to a user id that names no user")
  public void anOperatorAssignsTheTicketToAUserIdThatNamesNoUser() {
    context.setLastResponse(
        assign(operatorToken(), ticketId, Map.of("technicianId", UUID.randomUUID().toString())));
  }

  @When("an operator assigns a ticket id that names no ticket to a technician")
  public void anOperatorAssignsAnUnknownTicketToATechnician() {
    context.setLastResponse(
        assign(
            operatorToken(),
            UUID.randomUUID(),
            Map.of("technicianId", technician("Bruno Costa").id())));
  }

  @When("an operator assigns a ticket id that names no ticket to that user")
  public void anOperatorAssignsAnUnknownTicketToThatUser() {
    context.setLastResponse(
        assign(operatorToken(), UUID.randomUUID(), Map.of("technicianId", thatUserId)));
  }

  @When("an operator sends an assignment with no technician id")
  public void anOperatorSendsAnAssignmentWithNoTechnicianId() {
    context.setLastResponse(assign(operatorToken(), ticketId, Map.of()));
  }

  @When("an operator sends an assignment with the technician id {string}")
  public void anOperatorSendsAnAssignmentWithTheTechnicianId(String technicianId) {
    context.setLastResponse(
        assign(operatorToken(), ticketId, Map.of("technicianId", technicianId)));
  }

  @When("an operator assigns the ticket to the user id of {string} in uppercase")
  public void anOperatorAssignsTheTicketToTheUserIdInUppercase(String name) {
    var id = technician(name).id();
    var uppercase = id.toUpperCase(Locale.ROOT);
    assertThat(uppercase).as("a user id with letters").isNotEqualTo(id);
    context.setLastResponse(assign(operatorToken(), ticketId, Map.of("technicianId", uppercase)));
  }

  @When("an operator assigns the ticket to the user id of {string} without its last character")
  public void anOperatorAssignsTheTicketToTheUserIdWithoutItsLastCharacter(String name) {
    var id = technician(name).id();
    var shorter = id.substring(0, id.length() - 1);
    assertThat(shorter).hasSize(35);
    context.setLastResponse(assign(operatorToken(), ticketId, Map.of("technicianId", shorter)));
  }

  @When("an operator assigns the ticket to the user id of {string} with one more character")
  public void anOperatorAssignsTheTicketToTheUserIdWithOneMoreCharacter(String name) {
    var longer = technician(name).id() + "0";
    assertThat(longer).hasSize(37);
    context.setLastResponse(assign(operatorToken(), ticketId, Map.of("technicianId", longer)));
  }

  @When("an operator sends an assignment whose body is not JSON")
  public void anOperatorSendsAnAssignmentWhoseBodyIsNotJson() {
    context.setLastResponse(
        given()
            .auth()
            .oauth2(operatorToken())
            .contentType(ContentType.JSON)
            .body("technicianId=bruno")
            .when()
            .put(ASSIGN, ticketId));
  }

  @When("a user with only the technician role assigns it")
  public void aUserWithOnlyTheTechnicianRoleAssignsIt() {
    var technician = technician("Bruno Costa");
    context.setLastResponse(
        assign(technician.accessToken(), ticketId, Map.of("technicianId", technician.id())));
  }

  @When("a caller without a token assigns a ticket")
  public void aCallerWithoutATokenAssignsATicket() {
    context.setLastResponse(
        given()
            .contentType(ContentType.JSON)
            .body(Map.of("technicianId", UUID.randomUUID().toString()))
            .when()
            .put(ASSIGN, UUID.randomUUID()));
  }

  @When("{string} lists the tickets assigned to them")
  public void listsTheTicketsAssignedToThem(String name) {
    context.setLastResponse(assignedTo(technician(name).accessToken()));
  }

  @When("they list the tickets assigned to them")
  public void theyListTheTicketsAssignedToThem() {
    listsTheTicketsAssignedToThem(they);
  }

  @When("a user with only the operator role lists the tickets assigned to them")
  public void aUserWithOnlyTheOperatorRoleListsTheTicketsAssignedToThem() {
    context.setLastResponse(assignedTo(operatorToken()));
  }

  // --- Then ----------------------------------------------------------------------------------

  @Then("the ticket is assigned to {string}, at the time of the request")
  public void theTicketIsAssignedAtTheTimeOfTheRequest(String name) {
    theTicketIsAssignedTo(name);
    assertThat(Instant.parse(context.lastResponse().jsonPath().getString("assignedAt")))
        .isEqualTo(clock.instant());
    assertThat(storedAssignedAt()).isEqualTo(clock.instant());
  }

  @Then("the ticket is still {string}")
  public void theTicketIsStill(String status) {
    assertThat(context.lastResponse().jsonPath().getString("status")).isEqualTo(status);
    assertThat(storedTicket()).containsEntry("status", status);
  }

  @Then("the ticket is assigned to {string}")
  public void theTicketIsAssignedTo(String name) {
    var technicianId = technician(name).id();
    var response = context.lastResponse();
    assertThat(response.jsonPath().getString("id")).isEqualTo(ticketId.toString());
    assertThat(response.jsonPath().getString("technicianId")).isEqualTo(technicianId);
    assertThat(storedTicket()).containsEntry("technician_id", technicianId);
  }

  @Then("the ticket is assigned to {string} and no longer to {string}")
  public void theTicketIsAssignedToAndNoLongerTo(String name, String previous) {
    // The new technician replaces the previous one, with the time of the new assignment.
    theTicketIsAssignedAtTheTimeOfTheRequest(name);
    assertThat(storedTicket()).doesNotContainEntry("technician_id", technician(previous).id());
  }

  @Then("the ticket is assigned to {string}, still with the time of the first assignment")
  public void theTicketKeepsTheTimeOfTheFirstAssignment(String name) {
    theTicketIsAssignedTo(name);
    assertThat(Instant.parse(context.lastResponse().jsonPath().getString("assignedAt")))
        .isEqualTo(firstAssignedAt);
    assertThat(storedAssignedAt()).isEqualTo(firstAssignedAt);
  }

  @Then("the ticket is still assigned to nobody")
  public void theTicketIsStillAssignedToNobody() {
    var stored = storedTicket();
    assertThat(stored.get("technician_id")).isNull();
    assertThat(stored.get("assigned_at")).isNull();
    assertThat(stored).isEqualTo(ticketBefore);
  }

  @Then("the ticket does not change")
  public void theTicketDoesNotChange() {
    assertThat(storedTicket()).isEqualTo(ticketBefore);
  }

  @Then("the ticket's technician does not change")
  public void theTicketsTechnicianDoesNotChange() {
    assertThat(storedTicket())
        .containsEntry("technician_id", technician("Bruno Costa").id())
        .isEqualTo(ticketBefore);
  }

  @Then("the identity provider is not called")
  public void theIdentityProviderIsNotCalled() {
    assertThat(TechnicianDirectoryCalls.checks()).isZero();
  }

  @Then("the list contains the ticket for bike {string}")
  public void theListContainsTheTicketForBike(String code) {
    var response = context.lastResponse();
    assertThat(response.statusCode()).isEqualTo(200);
    var item = "find { it.id == '" + ticketId + "' }";
    assertThat(response.jsonPath().getString(item + ".vehicleCode")).isEqualTo(code);
    assertThat(response.jsonPath().getString(item + ".status")).isEqualTo("OPEN");
  }

  @Then("the list contains exactly the two tickets of {string}, the one due at {string} first")
  public void theListContainsExactlyTheTwoTicketsOf(String name, String firstDue) {
    var response = context.lastResponse();
    assertThat(response.statusCode()).isEqualTo(200);
    var own = ticketsOf(name);
    assertThat(own).hasSize(2).containsKey(firstDue);
    var first = own.get(firstDue);
    var second = own.values().stream().filter(id -> !id.equals(first)).findFirst().orElseThrow();
    assertThat(response.jsonPath().getList("id", String.class))
        .containsExactly(first.toString(), second.toString());
    assertThat(Instant.parse(response.jsonPath().getString("[0].slaDueAt")))
        .isEqualTo(tomorrowAt(firstDue));
  }

  @Then("the list is empty")
  public void theListIsEmpty() {
    assertThat(context.lastResponse().jsonPath().getList("$")).isEmpty();
  }

  @Then("the ticket is not in the list of {string}")
  public void theTicketIsNotInTheListOf(String name) {
    assertThat(listedIds(name)).doesNotContain(ticketId.toString());
  }

  @Then("the ticket is in the list of {string}")
  public void theTicketIsInTheListOf(String name) {
    assertThat(listedIds(name)).contains(ticketId.toString());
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

  private Map<String, UUID> ticketsOf(String name) {
    return ticketsByDeadline.computeIfAbsent(name, key -> new LinkedHashMap<>());
  }

  private static Response assign(String token, UUID ticket, Map<String, ?> body) {
    return given()
        .auth()
        .oauth2(token)
        .contentType(ContentType.JSON)
        .body(body)
        .when()
        .put(ASSIGN, ticket);
  }

  private static Response assignedTo(String token) {
    return given().auth().oauth2(token).when().get(ASSIGNED_TO_ME);
  }

  private List<String> listedIds(String name) {
    var response = assignedTo(technician(name).accessToken());
    assertThat(response.statusCode()).isEqualTo(200);
    return response.jsonPath().getList("id", String.class);
  }

  private Map<String, Object> storedTicket() {
    return jdbc.queryForMap(
        """
        select id, vehicle_id, status, description, opened_at, sla_due_at, technician_id,
               assigned_at
        from maintenance_ticket where id = ?
        """,
        ticketId);
  }

  private Instant storedAssignedAt() {
    return ((Timestamp) storedTicket().get("assigned_at")).toInstant();
  }

  private Instant tomorrowAt(String time) {
    return LocalDate.now(clock)
        .plusDays(1)
        .atTime(LocalTime.parse(time))
        .atZone(clock.getZone())
        .toInstant();
  }

  // An open ticket for bike EB-501, opened now and due tomorrow at the given time, assigned now
  // to the technician, or to nobody when technicianId is null.
  private UUID insertOpenTicket(String technicianId, String due) {
    var id = UUID.randomUUID();
    var now = Timestamp.from(clock.instant());
    jdbc.update(
        """
        insert into maintenance_ticket
            (id, vehicle_id, source, status, description, opened_at, sla_due_at, technician_id,
             assigned_at)
        select ?, v.id, 'OPERATOR', 'OPEN', 'Chain is loose', ?, ?, ?, ?
        from vehicle v where v.code = 'EB-501'
        """,
        id,
        now,
        Timestamp.from(tomorrowAt(due)),
        technicianId,
        technicianId == null ? null : now);
    return id;
  }

  private static void setBackendClientEnabled(boolean enabled) {
    var clients = TestKeycloak.realm().clients();
    var client = clients.findByClientId(TestKeycloak.BACKEND_CLIENT).getFirst();
    client.setEnabled(enabled);
    clients.get(client.getId()).update(client);
  }
}
