package com.riaride.acceptance;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import io.restassured.http.ContentType;
import io.restassured.path.json.JsonPath;
import io.restassured.response.Response;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

// Steps of RIA-113 (manage accounts and roles) and RIA-1148 (create accounts).
public class AccountAdministrationSteps {

  private static final String ACCOUNTS = "/api/v1/admin/accounts";
  private static final String TECHNICIAN_TICKETS = "/api/v1/tickets/assigned-to-me";
  private static final List<String> PLATFORM_ROLES =
      List.of("GUEST", "OPERATOR", "TECHNICIAN", "HOTEL_MANAGER", "ADMIN");

  private final ScenarioContext context;
  private final KeycloakTestUsers users;
  private final Map<String, KeycloakTestUsers.Account> accounts = new HashMap<>();
  private final Map<String, String> tokens = new HashMap<>();
  private final Map<String, NewAccount> created = new HashMap<>();
  private KeycloakTestUsers.LoggedInUser admin;

  // What the test knows about an account it asked the API to create.
  private record NewAccount(String email, String temporaryPassword) {}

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

  @When("the admin creates a {string} account for {string}")
  public void theAdminCreatesAnAccountFor(String role, String fullName) {
    create(admin.accessToken(), fullName, role, null);
  }

  @When("the admin creates a hotel manager account for {string} of {string}")
  public void theAdminCreatesAHotelManagerAccountFor(String fullName, String hotel) {
    create(admin.accessToken(), fullName, "HOTEL_MANAGER", hotelId(hotel));
  }

  @When("the admin creates a {string} account with the email of {string}")
  public void theAdminCreatesAnAccountWithTheEmailOf(String role, String fullName) {
    context.setLastResponse(
        post(admin.accessToken(), "Another Person", created.get(fullName).email(), role, null));
  }

  @When("the user tries to create a {string} account for {string}")
  public void theUserTriesToCreateAnAccountFor(String role, String fullName) {
    create(context.accessToken(), fullName, role, null);
  }

  @Then("the response holds a temporary password for the new account")
  public void theResponseHoldsATemporaryPassword() {
    var response = context.lastResponse();
    assertThat(response.jsonPath().getString("temporaryPassword")).hasSizeGreaterThanOrEqualTo(20);
    assertThat(response.jsonPath().getString("account.id")).isNotBlank();
    assertThat(response.getHeader("Cache-Control")).contains("no-store");
  }

  @Then("the temporary password of {string} must be changed before logging in")
  public void theTemporaryPasswordMustBeChanged(String fullName) {
    var account = created.get(fullName);
    // Keycloak says this only when the password is right; a wrong one is "Invalid user
    // credentials".
    assertThat(users.loginError(account.email(), account.temporaryPassword()))
        .isEqualTo("Account is not fully set up");
  }

  @When("{string} chooses their own password")
  public void choosesTheirOwnPassword(String fullName) {
    var account = created.get(fullName);
    var password = UUID.randomUUID().toString();
    users.chooseOwnPassword(account.email(), password);
    tokens.put(fullName, users.logIn(account.email(), password));
  }

  @Then("the token of {string} carries the {string} role and the hotel {string}")
  public void theTokenCarriesTheRoleAndTheHotel(String fullName, String role, String hotel) {
    var claims = claimsOf(tokens.get(fullName));
    assertThat(claims.getList("realm_access.roles", String.class)).contains(role);
    assertThat(claims.getString("hotel_id")).isEqualTo(hotelId(hotel));
  }

  @Then("the token of {string} carries only the {string} platform role")
  public void theTokenCarriesOnlyThePlatformRole(String fullName, String role) {
    var claims = claimsOf(tokens.get(fullName));
    assertThat(claims.getList("realm_access.roles", String.class))
        .filteredOn(PLATFORM_ROLES::contains)
        .containsExactly(role);
    assertThat(claims.getString("hotel_id")).isNull();
  }

  @Then("only one account has the email of {string}")
  public void onlyOneAccountHasTheEmailOf(String fullName) {
    assertThat(users.countWithEmail(created.get(fullName).email())).isEqualTo(1);
  }

  @Then("no account has the email of {string}")
  public void noAccountHasTheEmailOf(String fullName) {
    assertThat(users.countWithEmail(created.get(fullName).email())).isZero();
  }

  // The fixed ids of the V1 migration's seed.
  private static String hotelId(String hotel) {
    return switch (hotel) {
      case "Marés Centro" -> "00000000-0000-0000-0000-000000000001";
      case "Marés Praia" -> "00000000-0000-0000-0000-000000000002";
      case "Marés Salinas" -> "00000000-0000-0000-0000-000000000003";
      default -> throw new IllegalArgumentException("Unknown hotel " + hotel);
    };
  }

  // Asks the API for an account with a new synthetic email, and remembers what it answered.
  private void create(String token, String fullName, String role, String hotelId) {
    var email = "staff-" + UUID.randomUUID() + "@example.test";
    var response = post(token, fullName, email, role, hotelId);
    context.setLastResponse(response);
    var password =
        response.statusCode() == 201 ? response.jsonPath().getString("temporaryPassword") : null;
    created.put(fullName, new NewAccount(email, password));
  }

  private static Response post(
      String token, String fullName, String email, String role, String hotelId) {
    var names = fullName.split(" ", 2);
    var body = new HashMap<String, String>();
    body.put("firstName", names[0]);
    body.put("lastName", names[1]);
    body.put("email", email);
    body.put("role", role);
    if (hotelId != null) {
      body.put("hotelId", hotelId);
    }
    return given()
        .auth()
        .oauth2(token)
        .contentType(ContentType.JSON)
        .body(body)
        .when()
        .post(ACCOUNTS);
  }

  private static JsonPath claimsOf(String token) {
    var payload = Base64.getUrlDecoder().decode(token.split("\\.")[1]);
    return JsonPath.from(new String(payload, StandardCharsets.UTF_8));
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
