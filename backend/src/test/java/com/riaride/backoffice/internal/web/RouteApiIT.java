package com.riaride.backoffice.internal.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.startsWith;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.jayway.jsonpath.JsonPath;
import com.riaride.IntegrationTest;
import com.riaride.TestRows;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

// Integration test (Failsafe): POST /api/v1/routes (RIA-115), GET /api/v1/routes and
// GET /api/v1/routes/{id} (RIA-116), PUT and DELETE /api/v1/routes/{id} (RIA-1149), through the
// real security filter chain, with PostgreSQL in
// Testcontainers. Hotel managers publish routes from their own hotel, admins from any hotel;
// guests,
// hotel managers and admins read them. Each test adds its own hubs and removes what it added.
@IntegrationTest
class RouteApiIT {

  private static final String ROUTES = "/api/v1/routes";
  private static final String PROBLEM_JSON = "application/problem+json";
  private static final String MARES_CENTRO = TestRows.MARES_CENTRO;
  private static final String MARES_PRAIA = "00000000-0000-0000-0000-000000000002";

  private static final String MANAGER_PRAIA = "MANAGER_PRAIA";
  private static final String MANAGER_CENTRO = "MANAGER_CENTRO";
  private static final String ADMIN = "ADMIN";
  private static final String GUEST = "GUEST";
  private static final String GUEST_SUBJECT = UUID.randomUUID().toString();
  private static final String STAY_CODE = "RTEXK3H7";

  @Autowired private MockMvc mvc;

  @Autowired private JdbcTemplate jdbc;

  @Autowired private JwtDecoder jwtDecoder;

  private UUID praiaHub;
  private UUID centroHub;
  private UUID historic;
  private UUID saltPans;

  @BeforeEach
  void givenTokensAndHubs() {
    token(MANAGER_PRAIA, "HOTEL_MANAGER", UUID.randomUUID().toString(), MARES_PRAIA);
    token(MANAGER_CENTRO, "HOTEL_MANAGER", UUID.randomUUID().toString(), MARES_CENTRO);
    token(ADMIN, "ADMIN", UUID.randomUUID().toString(), null);
    token(GUEST, "GUEST", GUEST_SUBJECT, null);
    token("OPERATOR", "OPERATOR", UUID.randomUUID().toString(), null);
    token("TECHNICIAN", "TECHNICIAN", UUID.randomUUID().toString(), null);
    praiaHub = hotelHub("Marés Praia", MARES_PRAIA);
    centroHub = hotelHub("Marés Centro", MARES_CENTRO);
    historic = TestRows.touristSpot(jdbc, "Centro Histórico", 8);
    saltPans = TestRows.touristSpot(jdbc, "Salinas de Vila Ria", 8);
  }

  @AfterEach
  void removeWhatTheTestAdded() {
    var hubs = List.of(praiaHub, centroHub, historic, saltPans).toArray();
    jdbc.update("delete from route_stop");
    jdbc.update("delete from suggested_route");
    jdbc.update("delete from vehicle where hub_id in (?, ?, ?, ?)", hubs);
    jdbc.update("delete from hub where id in (?, ?, ?, ?)", hubs);
    jdbc.update("delete from guest where keycloak_id = ?", GUEST_SUBJECT);
    jdbc.update("delete from stay where stay_code = ?", STAY_CODE);
  }

  private void token(String value, String role, String subject, String hotelId) {
    var builder =
        Jwt.withTokenValue(value)
            .header("alg", "RS256")
            .subject(subject)
            .issuedAt(Instant.now())
            .expiresAt(Instant.now().plusSeconds(300))
            .claim("realm_access", Map.of("roles", List.of(role)));
    if (hotelId != null) {
      builder.claim("hotel_id", hotelId);
    }
    when(jwtDecoder.decode(value)).thenReturn(builder.build());
  }

  private UUID hotelHub(String name, String hotelId) {
    var id = UUID.randomUUID();
    jdbc.update(
        """
        insert into hub (id, name, kind, hotel_id, latitude, longitude, capacity)
        values (?, ?, 'HOTEL', ?::uuid, 40.64, -8.70, 10)
        """,
        id,
        name,
        hotelId);
    return id;
  }

  private void bike(String code, UUID hubId, String status, int battery) {
    jdbc.update(
        """
        insert into vehicle (id, code, type, status, hub_id, battery_pct)
        values (?, ?, 'E_BIKE', ?, ?, ?)
        """,
        UUID.randomUUID(),
        code,
        status,
        hubId,
        battery);
  }

  private static MockHttpServletRequestBuilder as(String token, MockHttpServletRequestBuilder req) {
    return token == null ? req : req.header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
  }

  private static MockHttpServletRequestBuilder publish(String json) {
    return post(ROUTES).contentType(MediaType.APPLICATION_JSON).content(json);
  }

  private static String route(String name, UUID... hubs) {
    var ids = new StringBuilder();
    for (var hub : hubs) {
      ids.append(ids.isEmpty() ? "" : ",").append('"').append(hub).append('"');
    }
    return "{\"name\": \"" + name + "\", \"hubIds\": [" + ids + "]}";
  }

  private int routes() {
    return jdbc.queryForObject("select count(*) from suggested_route", Integer.class);
  }

  private String publishedId(String token, String json) throws Exception {
    var body =
        mvc.perform(as(token, publish(json)))
            .andExpect(status().isCreated())
            .andReturn()
            .getResponse()
            .getContentAsString();
    return JsonPath.read(body, "$.id");
  }

  @Requirement("RIA-115")
  @Test
  void shouldPublishARouteFromTheManagersHotel() throws Exception {
    mvc.perform(
            as(
                MANAGER_PRAIA,
                publish(route("Ria em família", praiaHub, historic, saltPans, praiaHub))))
        .andExpect(status().isCreated())
        .andExpect(
            header().string(HttpHeaders.LOCATION, startsWith("http://localhost/api/v1/routes/")))
        .andExpect(jsonPath("$.name").value("Ria em família"))
        .andExpect(jsonPath("$.hotelId").value(MARES_PRAIA))
        .andExpect(jsonPath("$.stops.length()").value(4))
        .andExpect(jsonPath("$.stops[0].name").value("Marés Praia"))
        .andExpect(jsonPath("$.stops[1].name").value("Centro Histórico"))
        .andExpect(jsonPath("$.stops[2].name").value("Salinas de Vila Ria"))
        .andExpect(jsonPath("$.stops[3].hubId").value(praiaHub.toString()));

    assertThat(routes()).isEqualTo(1);
  }

  @Requirement("RIA-115")
  @Test
  void shouldLetAnAdminPublishARouteFromAnyHotel() throws Exception {
    mvc.perform(as(ADMIN, publish(route("Arte Nova", centroHub, historic, centroHub))))
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.hotelId").value(MARES_CENTRO));
  }

  @Requirement("RIA-115")
  @Test
  void shouldRefuseARouteFromAnotherHotelThanTheManagers() throws Exception {
    mvc.perform(as(MANAGER_CENTRO, publish(route("Volta", praiaHub, historic, praiaHub))))
        .andExpect(status().isForbidden())
        .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON))
        .andExpect(jsonPath("$.title").value("Hotel not managed"));

    assertThat(routes()).isZero();
  }

  @Requirement("RIA-115")
  @ParameterizedTest(name = "the role {0} cannot publish a route")
  @ValueSource(strings = {GUEST, "OPERATOR", "TECHNICIAN"})
  void shouldRefuseOtherRoles(String token) throws Exception {
    mvc.perform(as(token, publish(route("Volta", praiaHub, historic, praiaHub))))
        .andExpect(status().isForbidden());

    assertThat(routes()).isZero();
  }

  @Requirement("RIA-115")
  @Test
  void shouldRequireATokenToPublish() throws Exception {
    mvc.perform(as(null, publish(route("Volta", praiaHub, historic, praiaHub))))
        .andExpect(status().isUnauthorized());
  }

  @Requirement("RIA-115")
  @Test
  void shouldRefuseARouteThatDoesNotEndAtTheHotel() throws Exception {
    mvc.perform(as(MANAGER_PRAIA, publish(route("Volta", praiaHub, historic, saltPans))))
        .andExpect(status().isBadRequest())
        .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON))
        .andExpect(jsonPath("$.title").value("Invalid route"))
        .andExpect(jsonPath("$['invalid-params'][0].name").value("hubIds"))
        .andExpect(
            jsonPath("$['invalid-params'][0].reason")
                .value("A route ends at the hotel it starts from."));

    assertThat(routes()).isZero();
  }

  @Requirement("RIA-115")
  @Test
  void shouldRefuseAStopThatIsNotAHub() throws Exception {
    mvc.perform(as(ADMIN, publish(route("Volta", praiaHub, UUID.randomUUID(), praiaHub))))
        .andExpect(status().isBadRequest())
        .andExpect(
            jsonPath("$['invalid-params'][0].reason")
                .value("Every stop must be a hub of the network."));
  }

  // The value is never repeated in the problem detail (QA Manual 3.4).
  @Requirement("RIA-115")
  @ParameterizedTest(name = "the body {0} is refused")
  @ValueSource(
      strings = {
        "{\"hubIds\": []}",
        "{\"name\": \"Volta\"}",
        "{\"name\": \"Volta\", \"hubIds\": \"not a list\"}",
        "{\"name\": \"Volta\", \"hubIds\": [\"not-a-uuid\"]}",
        "{\"name\": 12, \"hubIds\": {}}"
      })
  void shouldRefuseAnInvalidBody(String json) throws Exception {
    mvc.perform(as(ADMIN, publish(json)))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.title").value("Invalid route"))
        .andExpect(jsonPath("$['invalid-params'][*].name", hasItem("hubIds")));

    assertThat(routes()).isZero();
  }

  @Requirement("RIA-115")
  @Test
  void shouldRefuseABodyThatIsNotJson() throws Exception {
    mvc.perform(as(ADMIN, publish("not json")))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.title").value("Invalid route"));
  }

  @Requirement("RIA-116")
  @Test
  void shouldShowARouteWithItsHubsInOrderAndTheBikesToBookAtTheFirstHub() throws Exception {
    bike("EB-511", praiaHub, "AVAILABLE", 80);
    bike("EB-512", praiaHub, "AVAILABLE", 15);
    bike("EB-513", praiaHub, "MAINTENANCE", 90);
    bike("EB-514", praiaHub, "AVAILABLE", 20);
    bike("EB-515", historic, "AVAILABLE", 90);
    var id = publishedId(MANAGER_PRAIA, route("Ria em família", praiaHub, historic, praiaHub));

    mvc.perform(as(GUEST, get(ROUTES + "/" + id)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.id").value(id))
        .andExpect(jsonPath("$.name").value("Ria em família"))
        .andExpect(jsonPath("$.stops[0].name").value("Marés Praia"))
        .andExpect(jsonPath("$.stops[1].name").value("Centro Histórico"))
        .andExpect(jsonPath("$.stops[2].name").value("Marés Praia"))
        .andExpect(jsonPath("$.bookableBikesAtStart").value(2));
  }

  // The guest's stay is at Marés Centro (TestRows), so its routes come first, then by name.
  @Requirement("RIA-116")
  @Test
  void shouldListTheRoutesFromTheGuestsHotelFirst() throws Exception {
    TestRows.guest(jdbc, STAY_CODE, "rita.almeida@example.test", GUEST_SUBJECT);
    publishedId(MANAGER_PRAIA, route("Amanhecer na Ria", praiaHub, historic, praiaHub));
    publishedId(ADMIN, route("Salinas", centroHub, saltPans, centroHub));
    publishedId(ADMIN, route("Arte Nova", centroHub, historic, centroHub));

    mvc.perform(as(GUEST, get(ROUTES)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.length()").value(3))
        .andExpect(jsonPath("$[0].name").value("Arte Nova"))
        .andExpect(jsonPath("$[1].name").value("Salinas"))
        .andExpect(jsonPath("$[2].name").value("Amanhecer na Ria"));

    mvc.perform(as(ADMIN, get(ROUTES))).andExpect(jsonPath("$[0].name").value("Amanhecer na Ria"));
  }

  @Requirement("RIA-116")
  @ParameterizedTest(name = "the role {0} reads the routes")
  @ValueSource(strings = {GUEST, MANAGER_PRAIA, ADMIN})
  void shouldLetGuestsManagersAndAdminsReadTheRoutes(String token) throws Exception {
    mvc.perform(as(token, get(ROUTES))).andExpect(status().isOk());
  }

  @Requirement("RIA-116")
  @ParameterizedTest(name = "the role {0} cannot read the routes")
  @ValueSource(strings = {"OPERATOR", "TECHNICIAN"})
  void shouldRefuseOtherRolesToReadTheRoutes(String token) throws Exception {
    mvc.perform(as(token, get(ROUTES))).andExpect(status().isForbidden());
  }

  @Requirement("RIA-116")
  @Test
  void shouldAnswer404ForARouteThatDoesNotExist() throws Exception {
    mvc.perform(as(GUEST, get(ROUTES + "/" + UUID.randomUUID())))
        .andExpect(status().isNotFound())
        .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON))
        .andExpect(jsonPath("$.title").value("Route not found"));
  }

  // As for tickets and hubs: a path id that is not a UUID is the client's mistake (review of #129).
  @Requirement("RIA-116")
  @Test
  void shouldAnswer400ForARouteIdThatIsNotAUuid() throws Exception {
    mvc.perform(as(GUEST, get(ROUTES + "/not-a-uuid")))
        .andExpect(status().isBadRequest())
        .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON))
        .andExpect(jsonPath("$.title").value("Invalid route id"))
        .andExpect(jsonPath("$.detail").value("The route id must be a UUID."));
  }

  private static MockHttpServletRequestBuilder change(String id, String json) {
    return put(ROUTES + "/" + id).contentType(MediaType.APPLICATION_JSON).content(json);
  }

  private String familyRoute() throws Exception {
    return publishedId(
        MANAGER_PRAIA, route("Ria em família", praiaHub, historic, saltPans, praiaHub));
  }

  @Requirement("RIA-1149")
  @ParameterizedTest
  @ValueSource(strings = {MANAGER_PRAIA, ADMIN})
  void shouldChangeARoutesNameAndStops(String token) throws Exception {
    var id = familyRoute();

    mvc.perform(as(token, change(id, route("Volta curta", praiaHub, saltPans, praiaHub))))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.id").value(id))
        .andExpect(jsonPath("$.name").value("Volta curta"))
        .andExpect(jsonPath("$.stops.length()").value(3));

    mvc.perform(as(GUEST, get(ROUTES + "/" + id)))
        .andExpect(jsonPath("$.name").value("Volta curta"))
        .andExpect(jsonPath("$.stops[1].name").value("Salinas de Vila Ria"))
        .andExpect(jsonPath("$.stops.length()").value(3));
  }

  @Requirement("RIA-1149")
  @Test
  void shouldRefuseInvalidChangesKeepingTheRoute() throws Exception {
    var id = familyRoute();

    mvc.perform(as(MANAGER_PRAIA, change(id, route("Volta", praiaHub, historic))))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.invalid-params[*].name").value(hasItem("hubIds")));
    mvc.perform(as(MANAGER_PRAIA, change(id, route("", praiaHub, historic, praiaHub))))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.invalid-params[*].name").value(hasItem("name")));

    mvc.perform(as(GUEST, get(ROUTES + "/" + id)))
        .andExpect(jsonPath("$.name").value("Ria em família"))
        .andExpect(jsonPath("$.stops.length()").value(4));
  }

  @Requirement("RIA-1149")
  @Test
  void shouldRefuseAnotherHotelsManager() throws Exception {
    var id = familyRoute();

    mvc.perform(as(MANAGER_CENTRO, change(id, route("Volta", centroHub, historic, centroHub))))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.title").value("Hotel not managed"));
    mvc.perform(as(MANAGER_CENTRO, delete(ROUTES + "/" + id)))
        .andExpect(status().isForbidden())
        .andExpect(jsonPath("$.title").value("Hotel not managed"));

    mvc.perform(as(GUEST, get(ROUTES + "/" + id)))
        .andExpect(jsonPath("$.name").value("Ria em família"));
  }

  @Requirement("RIA-1149")
  @Test
  void shouldRefuseAManagerMovingTheirRouteToAnotherHotel() throws Exception {
    var id = familyRoute();

    mvc.perform(as(MANAGER_PRAIA, change(id, route("Volta", centroHub, historic, centroHub))))
        .andExpect(status().isForbidden());
  }

  @Requirement("RIA-1149")
  @Test
  void shouldDeleteARouteSoThatItIsNoLongerListedOrFound() throws Exception {
    var id = familyRoute();

    mvc.perform(as(MANAGER_PRAIA, delete(ROUTES + "/" + id))).andExpect(status().isNoContent());

    mvc.perform(as(GUEST, get(ROUTES))).andExpect(jsonPath("$.length()").value(0));
    mvc.perform(as(GUEST, get(ROUTES + "/" + id))).andExpect(status().isNotFound());
    mvc.perform(as(MANAGER_PRAIA, delete(ROUTES + "/" + id))).andExpect(status().isNotFound());
    mvc.perform(as(ADMIN, change(id, route("Volta", praiaHub, historic, praiaHub))))
        .andExpect(status().isNotFound());
    assertThat(
            jdbc.queryForObject(
                "select count(*) from suggested_route where removed_at is not null", Integer.class))
        .isEqualTo(1);
  }

  @Requirement("RIA-1149")
  @Test
  void shouldNotPublishThroughARemovedHub() throws Exception {
    jdbc.update("update hub set removed_at = now() where id = ?", historic);

    mvc.perform(as(MANAGER_PRAIA, publish(route("Volta", praiaHub, historic, praiaHub))))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.invalid-params[*].name").value(hasItem("hubIds")));
  }
}
