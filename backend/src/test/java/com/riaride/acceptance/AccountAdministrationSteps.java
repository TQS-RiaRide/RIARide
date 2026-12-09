package com.riaride.acceptance;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import io.restassured.http.ContentType;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.stream.Collectors;

// Steps of RIA-113 (manage accounts and roles).
public class AccountAdministrationSteps {

  private static final String ACCOUNTS = "/api/v1/admin/accounts";
  private static final String TECHNICIAN_TICKETS = "/api/v1/tickets/assigned-to-me";

  private final ScenarioContext context;
  private final KeycloakTestUsers users;
  private final Map<String, KeycloakTestUsers.Account> accounts = new HashMap<>();
  private final Map<String, String> tokens = new HashMap<>();
  private KeycloakTestUsers.LoggedInUser admin;

  public AccountAdministrationSteps(ScenarioContext context, KeycloakTestUsers users) {
    this.context = context;
    this.users = users;
  }

  @Given("an admin {string} is logged in")
  public void anAdminIsLoggedIn(String fullName) {
    admin = users.logInUser(fullName, "ADMIN", null);
  }

  @Given("a RodaLeve account {string} with only the {string} role")
  public void aRodaLeveAccountWithOnlyTheRole(String fullName, String role) {
    var account = users.createAccount(fullName, role);
    accounts.put(fullName, account);
    tokens.put(fullName, users.logIn(account));
  }

  @Given("{string} cannot see the technician ticket list")
  public void cannotSeeTheTechnicianTicketList(String fullName) {
    assertThat(technicianTicketsStatus(fullName)).isEqualTo(403);
  }

  @When("the admin gives {string} the roles {string}")
  public void theAdminGivesTheRoles(String fullName, String roles) {
    changeRoles(accounts.get(fullName).id(), roles);
  }

  @When("the admin gives themself the roles {string}")
  public void theAdminGivesThemselfTheRoles(String roles) {
    changeRoles(admin.id(), roles);
  }

  @When("{string} logs in again")
  public void logsInAgain(String fullName) {
    tokens.put(fullName, users.logIn(accounts.get(fullName)));
  }

  @Then("{string} can see the technician ticket list")
  public void canSeeTheTechnicianTicketList(String fullName) {
    assertThat(technicianTicketsStatus(fullName)).isEqualTo(200);
  }

  @When("the admin deactivates the account of {string}")
  public void theAdminDeactivatesTheAccountOf(String fullName) {
    context.setLastResponse(
        given()
            .auth()
            .oauth2(admin.accessToken())
            .contentType(ContentType.JSON)
            .body("{\"active\": false}")
            .when()
            .put(ACCOUNTS + "/{id}/status", accounts.get(fullName).id()));
  }

  @Then("{string} can log in")
  public void canLogIn(String fullName) {
    assertThat(users.loginStatus(accounts.get(fullName))).isEqualTo(200);
  }

  @Then("the login of {string} is refused")
  public void theLoginOfIsRefused(String fullName) {
    assertThat(users.loginStatus(accounts.get(fullName))).isNotEqualTo(200);
  }

  @When("the user sends PUT {string} for {string} with body {string}")
  public void theUserSendsPutForWithBody(String path, String fullName, String body) {
    context.setLastResponse(
        given()
            .auth()
            .oauth2(context.accessToken())
            .contentType(ContentType.JSON)
            .body(body)
            .when()
            .put(path, accounts.get(fullName).id()));
  }

  private void changeRoles(String id, String roles) {
    var json =
        Arrays.stream(roles.split(","))
            .map(String::trim)
            .map(role -> "\"" + role + "\"")
            .collect(Collectors.joining(", ", "{\"roles\": [", "]}"));
    context.setLastResponse(
        given()
            .auth()
            .oauth2(admin.accessToken())
            .contentType(ContentType.JSON)
            .body(json)
            .when()
            .put(ACCOUNTS + "/{id}/roles", id));
  }

  private int technicianTicketsStatus(String fullName) {
    return given().auth().oauth2(tokens.get(fullName)).when().get(TECHNICIAN_TICKETS).statusCode();
  }
}
