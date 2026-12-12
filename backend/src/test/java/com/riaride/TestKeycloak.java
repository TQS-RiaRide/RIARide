package com.riaride;

import static io.restassured.RestAssured.given;

import dasniko.testcontainers.keycloak.KeycloakContainer;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.keycloak.admin.client.CreatedResponseUtil;
import org.keycloak.admin.client.resource.RealmResource;
import org.keycloak.representations.idm.ClientRepresentation;
import org.keycloak.representations.idm.CredentialRepresentation;
import org.keycloak.representations.idm.UserRepresentation;
import org.springframework.test.context.DynamicPropertyRegistry;

// One Keycloak test container per JVM, with the realm from infra/keycloak, shared by every
// test that needs it (acceptance and integration tests), so it starts only once per build.
public final class TestKeycloak {

  public static final String REALM = "riaride";
  public static final String BACKEND_CLIENT = "riaride-backend";
  // Allows the password grant, so tests can check a password; created here, never in the realm
  // file.
  private static final String LOGIN_CHECK_CLIENT = "riaride-login-check-tests";
  private static final String SPA_CLIENT = "riaride-spa";
  static final Duration ADMIN_TOKEN_LIFESPAN = Duration.ofHours(1);

  private static final KeycloakContainer CONTAINER =
      new KeycloakContainer("quay.io/keycloak/keycloak:26.8.0")
          .withRealmImportFile("/keycloak/riaride-realm.json");

  private TestKeycloak() {}

  public static synchronized KeycloakContainer container() {
    if (!CONTAINER.isRunning()) {
      CONTAINER.start();
      configureRealmsForTests();
    }
    return CONTAINER;
  }

  // The realms require HTTPS for requests that Keycloak does not see as local (sslRequired
  // "external"). Depending on the Docker setup, requests from the host to a published port can
  // arrive with a non-local source address, and every login then fails with "HTTPS required".
  // The test container is reached over plain HTTP only, so both realms accept it there. kcadm runs
  // inside the container, where the request is local. The realm file itself is not changed.
  //
  // The tests' admin client logs in to the master realm, whose access tokens last 60 seconds. When
  // the host sleeps, the Docker VM's clock falls behind and then jumps forward, so a token granted
  // just before the jump reaches Keycloak already expired, while the client, which counts on the
  // host's clock, still trusts it: HTTP 401 (RIA-1152). A longer lifespan outlives the jump.
  private static void configureRealmsForTests() {
    try {
      run(
          "/opt/keycloak/bin/kcadm.sh",
          "config",
          "credentials",
          "--server",
          "http://localhost:8080",
          "--realm",
          "master",
          "--user",
          CONTAINER.getAdminUsername(),
          "--password",
          CONTAINER.getAdminPassword());
      run(
          "/opt/keycloak/bin/kcadm.sh",
          "update",
          "realms/master",
          "-s",
          "sslRequired=NONE",
          "-s",
          "accessTokenLifespan=" + ADMIN_TOKEN_LIFESPAN.toSeconds());
      run("/opt/keycloak/bin/kcadm.sh", "update", "realms/" + REALM, "-s", "sslRequired=NONE");
    } catch (IOException failure) {
      throw new UncheckedIOException(failure);
    } catch (InterruptedException interrupted) {
      Thread.currentThread().interrupt();
      throw new IllegalStateException(interrupted);
    }
  }

  private static void run(String... command) throws IOException, InterruptedException {
    var result = CONTAINER.execInContainer(command);
    if (result.getExitCode() != 0) {
      throw new IllegalStateException(
          "kcadm failed in the Keycloak test container: " + result.getStderr());
    }
  }

  public static RealmResource realm() {
    return container().getKeycloakAdminClient().realm(REALM);
  }

  // Keycloak generates the backend client's secret when it imports the realm.
  public static String backendClientSecret() {
    return readBackendClientSecret();
  }

  private static String readBackendClientSecret() {
    var clients = realm().clients();
    var id = clients.findByClientId(BACKEND_CLIENT).getFirst().getId();
    return clients.get(id).getSecret().getValue();
  }

  public static List<UserRepresentation> usersWithEmail(String email) {
    return realm().users().searchByEmail(email, true);
  }

  public static void deleteUsersWithEmail(String email) {
    for (var user : usersWithEmail(email)) {
      realm().users().delete(user.getId()).close();
    }
  }

  // True when Keycloak accepts these credentials (password grant on a test-only client).
  public static boolean canLogIn(String username, String password) {
    createLoginCheckClientIfMissing();
    var status =
        given()
            .baseUri(container().getAuthServerUrl())
            .port(container().getHttpPort())
            .basePath("")
            .formParams(
                Map.of(
                    "grant_type", "password",
                    "client_id", LOGIN_CHECK_CLIENT,
                    "username", username,
                    "password", password))
            .when()
            .post("/realms/" + REALM + "/protocol/openid-connect/token")
            .statusCode();
    return status == 200;
  }

  private static synchronized void createLoginCheckClientIfMissing() {
    if (!realm().clients().findByClientId(LOGIN_CHECK_CLIENT).isEmpty()) {
      return;
    }
    var client = new ClientRepresentation();
    client.setClientId(LOGIN_CHECK_CLIENT);
    client.setPublicClient(true);
    client.setDirectAccessGrantsEnabled(true);
    client.setStandardFlowEnabled(false);
    var mappers = realm().clients().findByClientId(SPA_CLIENT).getFirst().getProtocolMappers();
    if (mappers != null) {
      mappers.forEach(mapper -> mapper.setId(null));
      client.setProtocolMappers(mappers);
    }
    realm().clients().create(client).close();
  }

  // A synthetic user logged in to the realm: their Keycloak id and an access token.
  public record TestUser(String id, String accessToken) {}

  // Creates a synthetic user with one realm role, or none when role is null, and logs them in
  // through the login-check client, which has the SPA's token mappers, so the token carries the
  // same claims as a token of the web app. Delete the user with deleteUser when done.
  public static TestUser logInWithRole(String role) {
    createLoginCheckClientIfMissing();
    var username = "user-" + UUID.randomUUID();
    var password = UUID.randomUUID().toString();
    var userId = createUserWithRole(username, password, role);
    String token =
        given()
            .baseUri(container().getAuthServerUrl())
            .port(container().getHttpPort())
            .basePath("")
            .formParams(
                Map.of(
                    "grant_type", "password",
                    "client_id", LOGIN_CHECK_CLIENT,
                    "scope", "openid",
                    "username", username,
                    "password", password))
            .when()
            .post("/realms/" + REALM + "/protocol/openid-connect/token")
            .then()
            .statusCode(200)
            .extract()
            .path("access_token");
    return new TestUser(userId, token);
  }

  public static void deleteUser(String userId) {
    realm().users().delete(userId).close();
  }

  private static String createUserWithRole(String username, String password, String role) {
    var user = new UserRepresentation();
    user.setUsername(username);
    user.setEmail(username + "@example.test");
    user.setEmailVerified(true);
    user.setFirstName("Test");
    user.setLastName(role == null ? "NoRole" : role);
    user.setEnabled(true);
    var credential = new CredentialRepresentation();
    credential.setType(CredentialRepresentation.PASSWORD);
    credential.setValue(password);
    credential.setTemporary(false);
    user.setCredentials(List.of(credential));
    String userId;
    try (var response = realm().users().create(user)) {
      userId = CreatedResponseUtil.getCreatedId(response);
    }
    if (role != null) {
      var realmRole = realm().roles().get(role).toRepresentation();
      realm().users().get(userId).roles().realmLevel().add(List.of(realmRole));
    }
    return userId;
  }

  // Points the application's token validation and its Admin API client at the container.
  public static void registerProperties(DynamicPropertyRegistry registry) {
    registry.add(
        "spring.security.oauth2.resourceserver.jwt.issuer-uri",
        () -> container().getAuthServerUrl() + "/realms/" + REALM);
    registry.add("riaride.keycloak.admin.base-url", () -> container().getAuthServerUrl());
    registry.add("riaride.keycloak.admin.realm", () -> REALM);
    registry.add("riaride.keycloak.admin.client-id", () -> BACKEND_CLIENT);
    registry.add("riaride.keycloak.admin.client-secret", TestKeycloak::backendClientSecret);
  }
}
