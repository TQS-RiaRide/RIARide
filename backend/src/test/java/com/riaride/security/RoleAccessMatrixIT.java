package com.riaride.security;

import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.nimbusds.jose.JOSEObjectType;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.riaride.TestKeycloak;
import com.riaride.TestcontainersConfiguration;
import io.restassured.http.ContentType;
import io.restassured.response.Response;
import io.restassured.specification.RequestSpecification;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;
import java.util.Date;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

// Integration test (Failsafe): who may call each endpoint of the API (RIA-86). Every endpoint
// is called by every role with a real access token from Keycloak in Testcontainers, validated by
// the application against Keycloak's JWKS, over HTTP with REST Assured.
//
// A role that may call an endpoint never gets 401 or 403, nor a server error: the body sent is
// empty, so the answer may be 400 or 404, but the request got past authorization. A user with no
// platform role may only read their own account. Every other role gets 403, and a
// request with no token, or a token Keycloak did not issue, gets 401; both as problem details.
// A forbidden role must get 403 whatever the body, before it is read or validated, so it learns
// nothing about the input rules.
//
// The matrix must list every endpoint of the application: a new endpoint fails
// shouldCoverEveryEndpointOfTheApplication until its roles are added here.
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@Import(TestcontainersConfiguration.class)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class RoleAccessMatrixIT {

  private static final String PROBLEM_JSON = "application/problem+json";
  private static final String ANY_ID = "00000000-0000-0000-0000-0000000000ff";

  // The platform roles, plus a Keycloak user with no platform role (only Keycloak's defaults):
  // such a user may read their own account but nothing else.
  enum Role {
    GUEST,
    OPERATOR,
    TECHNICIAN,
    HOTEL_MANAGER,
    ADMIN,
    NO_ROLE;

    String realmRole() {
      return this == NO_ROLE ? null : name();
    }
  }

  record Endpoint(String method, String pattern, String path, Set<Role> allowed) {

    @Override
    public String toString() {
      return method + " " + pattern;
    }
  }

  private static final Set<Role> EVERY_ROLE = Set.of(Role.values());

  // Roles per endpoint: Product Specification, API section (05-api.md).
  private static final List<Endpoint> ENDPOINTS =
      List.of(
          new Endpoint("GET", "/api/v1/me", "/api/v1/me", EVERY_ROLE),
          new Endpoint(
              "POST", "/api/v1/stays", "/api/v1/stays", Set.of(Role.HOTEL_MANAGER, Role.ADMIN)),
          // The stays that have not ended (RIA-1106): a manager without a hotel sees none.
          new Endpoint(
              "GET", "/api/v1/stays", "/api/v1/stays", Set.of(Role.HOTEL_MANAGER, Role.ADMIN)),
          // Early check-out and cancellation of a stay (RIA-1147): of the manager's hotel only.
          new Endpoint(
              "POST",
              "/api/v1/stays/{id}/check-out",
              "/api/v1/stays/00000000-0000-0000-0000-000000001147/check-out",
              Set.of(Role.HOTEL_MANAGER, Role.ADMIN)),
          new Endpoint(
              "POST",
              "/api/v1/stays/{id}/cancel",
              "/api/v1/stays/00000000-0000-0000-0000-000000001147/cancel",
              Set.of(Role.HOTEL_MANAGER, Role.ADMIN)),
          new Endpoint("POST", "/api/v1/hubs", "/api/v1/hubs", Set.of(Role.OPERATOR, Role.ADMIN)),
          // Renaming, moving and removing a hub (RIA-1149): the unknown id is a 404 or 400.
          new Endpoint(
              "PUT",
              "/api/v1/hubs/{hubId}",
              "/api/v1/hubs/" + ANY_ID,
              Set.of(Role.OPERATOR, Role.ADMIN)),
          new Endpoint(
              "DELETE",
              "/api/v1/hubs/{hubId}",
              "/api/v1/hubs/" + ANY_ID,
              Set.of(Role.OPERATOR, Role.ADMIN)),
          new Endpoint(
              "GET",
              "/api/v1/hubs",
              "/api/v1/hubs",
              Set.of(Role.GUEST, Role.OPERATOR, Role.TECHNICIAN, Role.HOTEL_MANAGER, Role.ADMIN)),
          new Endpoint(
              "POST",
              "/api/v1/hubs/{hubId}/vehicles",
              "/api/v1/hubs/" + ANY_ID + "/vehicles",
              Set.of(Role.OPERATOR, Role.ADMIN)),
          new Endpoint(
              "GET",
              "/api/v1/hubs/{hubId}/vehicles",
              "/api/v1/hubs/" + ANY_ID + "/vehicles",
              Set.of(Role.GUEST, Role.OPERATOR, Role.ADMIN)),
          new Endpoint(
              "PUT",
              "/api/v1/hubs/{hubId}/capacity",
              "/api/v1/hubs/" + ANY_ID + "/capacity",
              Set.of(Role.HOTEL_MANAGER, Role.ADMIN)),
          new Endpoint(
              "GET",
              "/api/v1/usage-rules",
              "/api/v1/usage-rules",
              Set.of(Role.HOTEL_MANAGER, Role.ADMIN)),
          new Endpoint(
              "PUT",
              "/api/v1/usage-rules",
              "/api/v1/usage-rules",
              Set.of(Role.HOTEL_MANAGER, Role.ADMIN)),
          new Endpoint(
              "GET",
              "/api/v1/usage-rules/hotels",
              "/api/v1/usage-rules/hotels",
              Set.of(Role.HOTEL_MANAGER, Role.ADMIN)),
          new Endpoint(
              "PUT",
              "/api/v1/usage-rules/hotels/{hotelId}",
              "/api/v1/usage-rules/hotels/" + ANY_ID,
              Set.of(Role.HOTEL_MANAGER, Role.ADMIN)),
          // The base pass prices (RIA-121): the empty body is refused with 400, so nothing changes.
          new Endpoint(
              "PUT",
              "/api/v1/pass-prices/{passType}",
              "/api/v1/pass-prices/ONE_DAY",
              Set.of(Role.HOTEL_MANAGER, Role.ADMIN)),
          new Endpoint(
              "GET", "/api/v1/kpis", "/api/v1/kpis", Set.of(Role.HOTEL_MANAGER, Role.ADMIN)),
          new Endpoint(
              "GET",
              "/api/v1/tech-metrics",
              "/api/v1/tech-metrics",
              Set.of(Role.HOTEL_MANAGER, Role.ADMIN)),
          // Suggested routes (RIA-115, RIA-116): the empty body is refused with 400, and an
          // unknown route is a 404, so nothing changes.
          new Endpoint(
              "POST", "/api/v1/routes", "/api/v1/routes", Set.of(Role.HOTEL_MANAGER, Role.ADMIN)),
          new Endpoint(
              "GET",
              "/api/v1/routes",
              "/api/v1/routes",
              Set.of(Role.GUEST, Role.HOTEL_MANAGER, Role.ADMIN)),
          new Endpoint(
              "GET",
              "/api/v1/routes/{id}",
              "/api/v1/routes/" + ANY_ID,
              Set.of(Role.GUEST, Role.HOTEL_MANAGER, Role.ADMIN)),
          // A returning guest's own stay (RIA-1142): these users have no guest account, so reading
          // is a 404, and the empty body is refused with 400, so nothing changes.
          new Endpoint(
              "GET", "/api/v1/guests/me/stay", "/api/v1/guests/me/stay", Set.of(Role.GUEST)),
          new Endpoint(
              "POST", "/api/v1/guests/me/stays", "/api/v1/guests/me/stays", Set.of(Role.GUEST)),
          // Editing and deleting a route (RIA-1149).
          new Endpoint(
              "PUT",
              "/api/v1/routes/{id}",
              "/api/v1/routes/" + ANY_ID,
              Set.of(Role.HOTEL_MANAGER, Role.ADMIN)),
          new Endpoint(
              "DELETE",
              "/api/v1/routes/{id}",
              "/api/v1/routes/" + ANY_ID,
              Set.of(Role.HOTEL_MANAGER, Role.ADMIN)),
          new Endpoint("POST", "/api/v1/passes", "/api/v1/passes", Set.of(Role.GUEST)),
          // The guest's passes, closed ones included (bug RIA-1140).
          new Endpoint("GET", "/api/v1/passes", "/api/v1/passes", Set.of(Role.GUEST)),
          new Endpoint(
              "GET", "/api/v1/passes/current", "/api/v1/passes/current", Set.of(Role.GUEST)),
          // Every registered bike, for the fleet dashboard (RIA-1139).
          new Endpoint(
              "GET", "/api/v1/vehicles", "/api/v1/vehicles", Set.of(Role.OPERATOR, Role.ADMIN)),
          new Endpoint(
              "PUT",
              "/api/v1/vehicles/{id}/status",
              "/api/v1/vehicles/" + ANY_ID + "/status",
              Set.of(Role.OPERATOR, Role.ADMIN)),
          // An operator moves a docked bike to another hub (RIA-133).
          new Endpoint(
              "PUT",
              "/api/v1/vehicles/{id}/hub",
              "/api/v1/vehicles/" + ANY_ID + "/hub",
              Set.of(Role.OPERATOR, Role.ADMIN)),
          new Endpoint("POST", "/api/v1/trips", "/api/v1/trips", Set.of(Role.GUEST)),
          new Endpoint("GET", "/api/v1/trips", "/api/v1/trips", Set.of(Role.GUEST)),
          new Endpoint("GET", "/api/v1/trips/{id}", "/api/v1/trips/" + ANY_ID, Set.of(Role.GUEST)),
          new Endpoint(
              "POST",
              "/api/v1/trips/{id}/end",
              "/api/v1/trips/" + ANY_ID + "/end",
              Set.of(Role.GUEST)),
          // A guest reports a problem with the bike of their trip (RIA-133).
          new Endpoint(
              "POST",
              "/api/v1/trips/{id}/problem",
              "/api/v1/trips/" + ANY_ID + "/problem",
              Set.of(Role.GUEST)),
          new Endpoint("POST", "/api/v1/reservations", "/api/v1/reservations", Set.of(Role.GUEST)),
          // The guest's current booking (RIA-1098).
          new Endpoint(
              "GET",
              "/api/v1/reservations/current",
              "/api/v1/reservations/current",
              Set.of(Role.GUEST)),
          new Endpoint(
              "GET",
              "/api/v1/reservations/{id}",
              "/api/v1/reservations/" + ANY_ID,
              Set.of(Role.GUEST)),
          new Endpoint(
              "POST", "/api/v1/tickets", "/api/v1/tickets", Set.of(Role.OPERATOR, Role.ADMIN)),
          // Assigning a ticket to a technician, and a technician's own tickets (RIA-93).
          new Endpoint(
              "PUT",
              "/api/v1/tickets/{id}/technician",
              "/api/v1/tickets/" + ANY_ID + "/technician",
              Set.of(Role.OPERATOR, Role.ADMIN)),
          new Endpoint(
              "GET",
              "/api/v1/tickets/assigned-to-me",
              "/api/v1/tickets/assigned-to-me",
              Set.of(Role.TECHNICIAN)),
          // Closing a ticket after the repair (RIA-94) and recording a battery swap (RIA-3822):
          // technicians only.
          new Endpoint(
              "POST",
              "/api/v1/tickets/{id}/close",
              "/api/v1/tickets/" + ANY_ID + "/close",
              Set.of(Role.TECHNICIAN)),
          new Endpoint(
              "POST",
              "/api/v1/tickets/{id}/battery-swap",
              "/api/v1/tickets/" + ANY_ID + "/battery-swap",
              Set.of(Role.TECHNICIAN)),
          // Closed tickets with their resolution notes (RIA-1145): every one for operators and
          // admins, and their own for technicians.
          new Endpoint(
              "GET",
              "/api/v1/tickets/closed",
              "/api/v1/tickets/closed",
              Set.of(Role.OPERATOR, Role.ADMIN)),
          new Endpoint(
              "GET",
              "/api/v1/tickets/assigned-to-me/closed",
              "/api/v1/tickets/assigned-to-me/closed",
              Set.of(Role.TECHNICIAN)),
          // The tickets page's open tickets with their out-of-SLA mark (RIA-95).
          new Endpoint(
              "GET", "/api/v1/tickets", "/api/v1/tickets", Set.of(Role.OPERATOR, Role.ADMIN)),
          // The operator's fleet dashboard (RIA-120).
          new Endpoint(
              "GET",
              "/api/v1/fleet-dashboard",
              "/api/v1/fleet-dashboard",
              Set.of(Role.OPERATOR, Role.ADMIN)),
          new Endpoint(
              "GET",
              "/api/v1/technicians",
              "/api/v1/technicians",
              Set.of(Role.OPERATOR, Role.ADMIN)),
          // Account administration (RIA-113): admins only.
          // Creating an account (RIA-1148): the empty body is refused with 400, so nothing changes.
          new Endpoint(
              "POST", "/api/v1/admin/accounts", "/api/v1/admin/accounts", Set.of(Role.ADMIN)),
          new Endpoint(
              "GET", "/api/v1/admin/accounts", "/api/v1/admin/accounts", Set.of(Role.ADMIN)),
          new Endpoint(
              "PUT",
              "/api/v1/admin/accounts/{id}/roles",
              "/api/v1/admin/accounts/" + ANY_ID + "/roles",
              Set.of(Role.ADMIN)),
          new Endpoint(
              "PUT",
              "/api/v1/admin/accounts/{id}/status",
              "/api/v1/admin/accounts/" + ANY_ID + "/status",
              Set.of(Role.ADMIN)));

  // Forbidden roles get 403 even when the path or query is malformed, before it is converted.
  private static final List<Endpoint> MALFORMED_REQUESTS =
      List.of(
          new Endpoint(
              "POST",
              "/api/v1/stays/{id}/check-out",
              "/api/v1/stays/not-a-uuid/check-out",
              Set.of(Role.HOTEL_MANAGER, Role.ADMIN)),
          new Endpoint(
              "POST",
              "/api/v1/stays/{id}/cancel",
              "/api/v1/stays/not-a-uuid/cancel",
              Set.of(Role.HOTEL_MANAGER, Role.ADMIN)),
          new Endpoint(
              "POST",
              "/api/v1/hubs/{hubId}/vehicles",
              "/api/v1/hubs/not-a-uuid/vehicles",
              Set.of(Role.OPERATOR, Role.ADMIN)),
          new Endpoint(
              "GET",
              "/api/v1/hubs/{hubId}/vehicles",
              "/api/v1/hubs/not-a-uuid/vehicles?type=NOT_A_TYPE",
              Set.of(Role.GUEST, Role.OPERATOR, Role.ADMIN)),
          new Endpoint(
              "PUT",
              "/api/v1/hubs/{hubId}/capacity",
              "/api/v1/hubs/not-a-uuid/capacity",
              Set.of(Role.HOTEL_MANAGER, Role.ADMIN)),
          new Endpoint(
              "PUT",
              "/api/v1/hubs/{hubId}",
              "/api/v1/hubs/not-a-uuid",
              Set.of(Role.OPERATOR, Role.ADMIN)),
          new Endpoint(
              "DELETE",
              "/api/v1/hubs/{hubId}",
              "/api/v1/hubs/not-a-uuid",
              Set.of(Role.OPERATOR, Role.ADMIN)),
          new Endpoint(
              "DELETE",
              "/api/v1/routes/{id}",
              "/api/v1/routes/not-a-uuid",
              Set.of(Role.HOTEL_MANAGER, Role.ADMIN)),
          new Endpoint(
              "PUT",
              "/api/v1/vehicles/{id}/status",
              "/api/v1/vehicles/not-a-uuid/status",
              Set.of(Role.OPERATOR, Role.ADMIN)),
          new Endpoint(
              "PUT",
              "/api/v1/vehicles/{id}/hub",
              "/api/v1/vehicles/not-a-uuid/hub",
              Set.of(Role.OPERATOR, Role.ADMIN)),
          new Endpoint(
              "POST", "/api/v1/trips/{id}/end", "/api/v1/trips/not-a-uuid/end", Set.of(Role.GUEST)),
          new Endpoint(
              "POST",
              "/api/v1/trips/{id}/problem",
              "/api/v1/trips/not-a-uuid/problem",
              Set.of(Role.GUEST)),
          new Endpoint(
              "PUT",
              "/api/v1/tickets/{id}/technician",
              "/api/v1/tickets/not-a-uuid/technician",
              Set.of(Role.OPERATOR, Role.ADMIN)),
          new Endpoint(
              "POST",
              "/api/v1/tickets/{id}/close",
              "/api/v1/tickets/not-a-uuid/close",
              Set.of(Role.TECHNICIAN)),
          new Endpoint(
              "POST",
              "/api/v1/tickets/{id}/battery-swap",
              "/api/v1/tickets/not-a-uuid/battery-swap",
              Set.of(Role.TECHNICIAN)),
          new Endpoint(
              "GET",
              "/api/v1/reservations/{id}",
              "/api/v1/reservations/not-a-uuid",
              Set.of(Role.GUEST)),
          new Endpoint(
              "PUT",
              "/api/v1/pass-prices/{passType}",
              "/api/v1/pass-prices/NOT_A_PASS_TYPE",
              Set.of(Role.HOTEL_MANAGER, Role.ADMIN)),
          new Endpoint(
              "GET",
              "/api/v1/routes/{id}",
              "/api/v1/routes/not-a-uuid",
              Set.of(Role.GUEST, Role.HOTEL_MANAGER, Role.ADMIN)));

  // Open to everyone, with or without a token.
  private static final List<Endpoint> PUBLIC_ENDPOINTS =
      List.of(
          new Endpoint("POST", "/api/v1/guests", "/api/v1/guests", EVERY_ROLE),
          // The base pass prices (RIA-121), which the landing page shows before login.
          new Endpoint("GET", "/api/v1/pass-prices", "/api/v1/pass-prices", EVERY_ROLE),
          // The GBFS feed of the network (RIA-1116), public like every GBFS feed.
          gbfs("gbfs"),
          gbfs("system_information"),
          gbfs("vehicle_types"),
          gbfs("station_information"),
          gbfs("station_status"));

  private static Endpoint gbfs(String feed) {
    var path = "/api/v1/gbfs/" + feed + ".json";
    return new Endpoint("GET", path, path, EVERY_ROLE);
  }

  @DynamicPropertySource
  static void keycloakProperties(DynamicPropertyRegistry registry) {
    TestKeycloak.registerProperties(registry);
  }

  @LocalServerPort private int port;

  @Autowired
  @Qualifier("requestMappingHandlerMapping")
  private RequestMappingHandlerMapping handlerMapping;

  private final Map<Role, TestKeycloak.TestUser> users = new EnumMap<>(Role.class);

  @BeforeAll
  void logInOneUserPerRole() {
    for (var role : Role.values()) {
      users.put(role, TestKeycloak.logInWithRole(role.realmRole()));
    }
  }

  @AfterAll
  void deleteTheUsers() {
    users.values().forEach(user -> TestKeycloak.deleteUser(user.id()));
  }

  private String token(Role role) {
    return users.get(role).accessToken();
  }

  private RequestSpecification request() {
    return given().port(port).basePath("").contentType(ContentType.JSON).body("{}");
  }

  private static Response send(RequestSpecification request, Endpoint endpoint) {
    return request.when().request(endpoint.method(), endpoint.path());
  }

  static Stream<Arguments> everyRoleOnEveryEndpoint() {
    return ENDPOINTS.stream()
        .flatMap(endpoint -> Stream.of(Role.values()).map(role -> Arguments.of(endpoint, role)));
  }

  static Stream<Arguments> forbiddenRolesOnMalformedRequests() {
    return MALFORMED_REQUESTS.stream()
        .flatMap(endpoint ->
            Stream.of(Role.values())
                .filter(role -> !endpoint.allowed().contains(role))
                .map(role -> Arguments.of(endpoint, role)));
  }

  static Stream<Endpoint> protectedEndpoints() {
    return ENDPOINTS.stream();
  }

  static Stream<Endpoint> publicEndpoints() {
    return PUBLIC_ENDPOINTS.stream();
  }

  @Requirement("RIA-86")
  @ParameterizedTest(name = "{1} on {0}")
  @MethodSource("everyRoleOnEveryEndpoint")
  void shouldLetOnlyTheEndpointRolesThroughAndRefuseTheOthersWith403(Endpoint endpoint, Role role) {
    var response = send(request().auth().oauth2(token(role)), endpoint);

    if (endpoint.allowed().contains(role)) {
      assertThat(response.statusCode())
          .as("%s may call %s", role, endpoint)
          .isNotIn(401, 403)
          .isLessThan(500);
    } else {
      assertThat(response.statusCode()).as("%s may not call %s", role, endpoint).isEqualTo(403);
      assertThat(response.contentType()).startsWith(PROBLEM_JSON);
      assertThat(response.jsonPath().getInt("status")).isEqualTo(403);
    }
  }

  @Requirement("RIA-86")
  @ParameterizedTest(name = "{1} on {0}")
  @MethodSource("forbiddenRolesOnMalformedRequests")
  void shouldRefuseAForbiddenRoleWith403EvenWhenThePathIsMalformed(Endpoint endpoint, Role role) {
    var response = send(request().auth().oauth2(token(role)), endpoint);

    assertThat(response.statusCode()).as("%s on %s", role, endpoint.path()).isEqualTo(403);
  }

  @Requirement("RIA-86")
  @ParameterizedTest(name = "{0}")
  @MethodSource("protectedEndpoints")
  void shouldRefuseARequestWithoutATokenWith401(Endpoint endpoint) {
    var response = send(request(), endpoint);

    assertThat(response.statusCode()).isEqualTo(401);
    assertThat(response.header("WWW-Authenticate")).isEqualTo("Bearer");
    assertThat(response.contentType()).startsWith(PROBLEM_JSON);
  }

  @Requirement("RIA-86")
  @ParameterizedTest(name = "{0}")
  @MethodSource("protectedEndpoints")
  void shouldRefuseATokenWhoseRolesWereEditedWith401(Endpoint endpoint) {
    var guestTokenMadeAdmin = withPayloadEdited(token(Role.GUEST), "\"GUEST\"", "\"ADMIN\"");

    var response = send(request().auth().oauth2(guestTokenMadeAdmin), endpoint);

    assertThat(response.statusCode()).isEqualTo(401);
    assertThat(response.header("WWW-Authenticate")).contains("invalid_token");
  }

  @Requirement("RIA-86")
  @ParameterizedTest(name = "{0}")
  @MethodSource("protectedEndpoints")
  void shouldRefuseATokenSignedWithAnotherKeyWith401(Endpoint endpoint) throws Exception {
    var response = send(request().auth().oauth2(adminTokenSignedByAnotherIssuer()), endpoint);

    assertThat(response.statusCode()).isEqualTo(401);
    assertThat(response.header("WWW-Authenticate")).contains("invalid_token");
  }

  @Requirement("RIA-86")
  @ParameterizedTest(name = "{0}")
  @MethodSource("protectedEndpoints")
  void shouldRefuseATokenThatIsNotAJwtWith401(Endpoint endpoint) {
    var response = send(request().auth().oauth2("not-a-jwt"), endpoint);

    assertThat(response.statusCode()).isEqualTo(401);
  }

  @Requirement("RIA-86")
  @ParameterizedTest(name = "{0}")
  @MethodSource("publicEndpoints")
  void shouldLetAnyoneCallAPublicEndpointWithoutAToken(Endpoint endpoint) {
    assertThat(send(request(), endpoint).statusCode()).isNotIn(401, 403).isLessThan(500);
  }

  @Requirement("RIA-86")
  @Test
  void shouldLetAnyoneReadTheHealthWithoutAToken() {
    given().port(port).basePath("").when().get("/actuator/health").then().statusCode(200);
  }

  @Requirement("RIA-86")
  @Test
  void shouldCoverEveryEndpointOfTheApplication() {
    var applicationEndpoints =
        handlerMapping.getHandlerMethods().entrySet().stream()
            .filter(
                entry -> entry.getValue().getBeanType().getPackageName().startsWith("com.riaride"))
            .flatMap(entry ->
                entry.getKey().getMethodsCondition().getMethods().stream()
                    .flatMap(method ->
                        entry.getKey().getPatternValues().stream()
                            .map(pattern -> method.name() + " " + pattern)))
            .collect(Collectors.toSet());
    var listedEndpoints =
        Stream.concat(ENDPOINTS.stream(), PUBLIC_ENDPOINTS.stream())
            .map(Endpoint::toString)
            .collect(Collectors.toSet());

    assertThat(applicationEndpoints).containsExactlyInAnyOrderElementsOf(listedEndpoints);
  }

  // Changes the token's claims without signing it again, as an attacker would.
  private static String withPayloadEdited(String token, String from, String to) {
    var parts = token.split("\\.");
    var decoder = Base64.getUrlDecoder();
    var encoder = Base64.getUrlEncoder().withoutPadding();
    var payload = new String(decoder.decode(parts[1]), StandardCharsets.UTF_8);
    assertThat(payload).contains(from);
    var edited = encoder.encodeToString(payload.replace(from, to).getBytes(StandardCharsets.UTF_8));
    return parts[0] + "." + edited + "." + parts[2];
  }

  // A well-formed token with the admin role and the realm's issuer, but signed with a key that
  // Keycloak does not publish.
  private static String adminTokenSignedByAnotherIssuer() throws Exception {
    var key = new RSAKeyGenerator(2048).keyID(UUID.randomUUID().toString()).generate();
    var now = Instant.now();
    var claims =
        new JWTClaimsSet.Builder()
            .issuer(TestKeycloak.container().getAuthServerUrl() + "/realms/" + TestKeycloak.REALM)
            .subject(UUID.randomUUID().toString())
            .issueTime(Date.from(now))
            .expirationTime(Date.from(now.plusSeconds(300)))
            .claim("realm_access", Map.of("roles", List.of("ADMIN")))
            .build();
    var jwt =
        new SignedJWT(
            new JWSHeader.Builder(JWSAlgorithm.RS256)
                .keyID(key.getKeyID())
                .type(JOSEObjectType.JWT)
                .build(),
            claims);
    jwt.sign(new RSASSASigner(key));
    return jwt.serialize();
  }
}
