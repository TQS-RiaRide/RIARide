package com.riaride.acceptance;

import static io.restassured.RestAssured.given;

import io.cucumber.spring.ScenarioScope;
import io.restassured.response.Response;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.keycloak.admin.client.CreatedResponseUtil;
import org.keycloak.admin.client.resource.RealmResource;
import org.keycloak.representations.idm.ClientRepresentation;
import org.keycloak.representations.idm.CredentialRepresentation;
import org.keycloak.representations.idm.UserRepresentation;
import org.springframework.stereotype.Component;

// Creates synthetic users in the Keycloak test container and logs them in.
// The password grant is enabled only on a client created here, at test time;
// the realm in infra/keycloak never allows it.
// Scenario-scoped so that other Spring tests, which also scan this package,
// never create it and never start Keycloak.
@Component
@ScenarioScope
public class KeycloakTestUsers {

  private static final String TEST_CLIENT = "riaride-acceptance-tests";
  private static final String SPA_CLIENT = "riaride-spa";

  private final RealmResource realm;

  public KeycloakTestUsers() {
    this.realm =
        CucumberSpringConfiguration.KEYCLOAK
            .getKeycloakAdminClient()
            .realm(CucumberSpringConfiguration.REALM);
    createTestClientIfMissing();
  }

  // The test client issues the same claims as the SPA: it copies the SPA's token mappers
  // (hotel_id) from the realm file, so the tests exercise the real realm configuration.
  private void createTestClientIfMissing() {
    if (!realm.clients().findByClientId(TEST_CLIENT).isEmpty()) {
      return;
    }
    var spa = realm.clients().findByClientId(SPA_CLIENT).getFirst();
    var client = new ClientRepresentation();
    client.setClientId(TEST_CLIENT);
    client.setPublicClient(true);
    client.setDirectAccessGrantsEnabled(true);
    client.setStandardFlowEnabled(false);
    var mappers = spa.getProtocolMappers();
    for (var mapper : mappers) {
      mapper.setId(null);
    }
    client.setProtocolMappers(mappers);
    realm.clients().create(client).close();
  }

  // A synthetic user created here: their Keycloak id (the token subject) and an access token.
  public record LoggedInUser(String id, String accessToken) {}

  // Creates a user with one realm role and, when given, the hotel they manage,
  // and returns an access token for them.
  public String logIn(String fullName, String role, String hotelId) {
    return logInUser(fullName, role, hotelId).accessToken();
  }

  // A new access token for these credentials (RIA-1148).
  public String logIn(String username, String password) {
    return accessToken(username, password);
  }

  // A new access token for the account, carrying the realm roles it has now.
  public String logIn(Account account) {
    return accessToken(account.username(), account.password());
  }

  // As logIn, also returning the user's Keycloak id, for steps that name the user in a request
  // (a ticket's technician, RIA-93).
  public LoggedInUser logInUser(String fullName, String role, String hotelId) {
    var username = "user-" + UUID.randomUUID();
    var password = UUID.randomUUID().toString();
    var userId = createUser(username, password, fullName, role, hotelId);
    return new LoggedInUser(userId, accessToken(username, password));
  }

  // Creates a user with one realm role who never logs in, and returns their Keycloak id.
  public String createUser(String fullName, String role) {
    return createUser(
        "user-" + UUID.randomUUID(), UUID.randomUUID().toString(), fullName, role, null);
  }

  private String createUser(
      String username, String password, String fullName, String role, String hotelId) {
    var names = fullName.split(" ", 2);
    var user = new UserRepresentation();
    user.setUsername(username);
    user.setEmail(username + "@example.test");
    user.setEmailVerified(true);
    user.setFirstName(names[0]);
    user.setLastName(names.length > 1 ? names[1] : names[0]);
    user.setEnabled(true);
    if (hotelId != null) {
      user.setAttributes(Map.of("hotel_id", List.of(hotelId)));
    }
    var credential = new CredentialRepresentation();
    credential.setType(CredentialRepresentation.PASSWORD);
    credential.setValue(password);
    credential.setTemporary(false);
    user.setCredentials(List.of(credential));

    String userId;
    try (var response = realm.users().create(user)) {
      userId = CreatedResponseUtil.getCreatedId(response);
    }
    var realmRole = realm.roles().get(role).toRepresentation();
    realm.users().get(userId).roles().realmLevel().add(List.of(realmRole));
    return userId;
  }

  // A synthetic account whose credentials the test keeps, so the user can log in again (RIA-113).
  public record Account(String id, String username, String password) {}

  // Creates a user with one realm role and keeps their credentials, without logging them in.
  public Account createAccount(String fullName, String role) {
    var username = "user-" + UUID.randomUUID();
    var password = UUID.randomUUID().toString();
    return new Account(createUser(username, password, fullName, role, null), username, password);
  }

  // The HTTP status of a login attempt: 200 when Keycloak accepts it.
  public int loginStatus(Account account) {
    return tokenRequest(account.username(), account.password()).statusCode();
  }

  // Why Keycloak refused the login (RIA-1148).
  public String loginError(String username, String password) {
    return tokenRequest(username, password).jsonPath().getString("error_description");
  }

  // What Keycloak's "update password" page does for a temporary password (RIA-1148): the user's
  // own password replaces it and the required action is done.
  public void chooseOwnPassword(String email, String password) {
    var credential = new CredentialRepresentation();
    credential.setType(CredentialRepresentation.PASSWORD);
    credential.setValue(password);
    credential.setTemporary(false);
    var user = realm.users().get(realm.users().searchByEmail(email, true).getFirst().getId());
    user.resetPassword(credential);
    var representation = user.toRepresentation();
    representation.setRequiredActions(List.of());
    user.update(representation);
  }

  public int countWithEmail(String email) {
    return realm.users().searchByEmail(email, true).size();
  }

  // Disables the user's account in Keycloak: they keep their roles but can no longer sign in.
  public void disable(String userId) {
    var user = realm.users().get(userId);
    var representation = user.toRepresentation();
    representation.setEnabled(false);
    user.update(representation);
  }

  private String accessToken(String username, String password) {
    return tokenRequest(username, password).then().statusCode(200).extract().path("access_token");
  }

  private Response tokenRequest(String username, String password) {
    return given()
        .baseUri(CucumberSpringConfiguration.KEYCLOAK.getAuthServerUrl())
        .port(CucumberSpringConfiguration.KEYCLOAK.getHttpPort())
        .basePath("")
        .formParams(
            Map.of(
                "grant_type", "password",
                "client_id", TEST_CLIENT,
                "scope", "openid",
                "username", username,
                "password", password))
        .when()
        .post("/realms/" + CucumberSpringConfiguration.REALM + "/protocol/openid-connect/token");
  }
}
