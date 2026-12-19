package com.riaride.passes.internal.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.riaride.FixedClockConfiguration;
import com.riaride.IntegrationTest;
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

// Integration test (Failsafe): GET /api/v1/usage-rules/hotels and
// PUT /api/v1/usage-rules/hotels/{hotelId} (RIA-3823, BR14) through the real security filter chain,
// with PostgreSQL in Testcontainers.
@IntegrationTest
class HotelVehicleTypeRuleApiIT {

  private static final String HOTEL_RULES = "/api/v1/usage-rules/hotels";
  private static final String PROBLEM_JSON = "application/problem+json";

  private static final UUID MARES_CENTRO = UUID.fromString("00000000-0000-0000-0000-000000000001");
  private static final UUID MARES_PRAIA = UUID.fromString("00000000-0000-0000-0000-000000000002");

  private static final String ADMIN = "ADMIN";
  private static final String MANAGER_CENTRO = "MANAGER_CENTRO";
  private static final String MANAGER_PRAIA = "MANAGER_PRAIA";

  @Autowired private MockMvc mvc;

  @Autowired private JdbcTemplate jdbc;

  @Autowired private JwtDecoder jwtDecoder;

  @BeforeEach
  void tokens() {
    when(jwtDecoder.decode(ADMIN)).thenReturn(jwt(ADMIN, null));
    when(jwtDecoder.decode(MANAGER_CENTRO))
        .thenReturn(jwt("HOTEL_MANAGER", MARES_CENTRO.toString()));
    when(jwtDecoder.decode(MANAGER_PRAIA)).thenReturn(jwt("HOTEL_MANAGER", MARES_PRAIA.toString()));
    for (var role : List.of("GUEST", "OPERATOR", "TECHNICIAN")) {
      when(jwtDecoder.decode(role)).thenReturn(jwt(role, null));
    }
  }

  @AfterEach
  void resetSeededRules() {
    jdbc.update("delete from hotel_allowed_vehicle_type");
    jdbc.update(
        "update hotel_vehicle_type_rule set updated_at = timestamptz '1970-01-01T00:00:00Z',"
            + " version = 0");
    jdbc.update(
        """
        insert into hotel_allowed_vehicle_type (hotel_id, vehicle_type)
        select h.id, t.vehicle_type
        from hotel h
        cross join (values ('E_BIKE'), ('E_SCOOTER')) as t(vehicle_type)
        """);
  }

  private static Jwt jwt(String role, String hotelId) {
    var builder =
        Jwt.withTokenValue(role + (hotelId == null ? "" : "-" + hotelId))
            .header("alg", "RS256")
            .subject(UUID.randomUUID().toString())
            .issuedAt(Instant.now())
            .expiresAt(Instant.now().plusSeconds(300))
            .claim("realm_access", Map.of("roles", List.of(role)));
    if (hotelId != null) {
      builder.claim("hotel_id", hotelId);
    }
    return builder.build();
  }

  private static MockHttpServletRequestBuilder as(String token, MockHttpServletRequestBuilder req) {
    return token == null ? req : req.header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
  }

  private static MockHttpServletRequestBuilder update(UUID hotelId, String json) {
    return put(HOTEL_RULES + "/{hotelId}", hotelId)
        .contentType(MediaType.APPLICATION_JSON)
        .content(json);
  }

  private int storedRules() {
    return jdbc.queryForObject("select count(*) from hotel_vehicle_type_rule", Integer.class);
  }

  @Requirement("RIA-3823")
  @Test
  void shouldListAllThreeHotelsWithAllTypesAllowedByDefaultForAdmin() throws Exception {
    mvc.perform(as(ADMIN, get(HOTEL_RULES)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$", hasSize(3)))
        .andExpect(jsonPath("$[0].allowedTypes", contains("E_BIKE", "E_SCOOTER")))
        .andExpect(jsonPath("$[0].updatedAt").value("1970-01-01T00:00:00Z"));
  }

  @Requirement("RIA-3823")
  @Test
  void shouldListOnlyTheManagedHotelForHotelManager() throws Exception {
    mvc.perform(as(MANAGER_CENTRO, get(HOTEL_RULES)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$", hasSize(1)))
        .andExpect(jsonPath("$[0].hotelId").value(MARES_CENTRO.toString()))
        .andExpect(jsonPath("$[0].hotelName").value("Marés Centro"))
        .andExpect(jsonPath("$[0].allowedTypes", contains("E_BIKE", "E_SCOOTER")));
  }

  @Requirement("RIA-3823")
  @Test
  void shouldLetHotelManagerUpdateAllowedTypesForOwnHotel() throws Exception {
    mvc.perform(as(MANAGER_CENTRO, update(MARES_CENTRO, "{\"allowedTypes\": [\"E_SCOOTER\"]}")))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.hotelId").value(MARES_CENTRO.toString()))
        .andExpect(jsonPath("$.allowedTypes", contains("E_SCOOTER")))
        .andExpect(jsonPath("$.updatedAt").value(FixedClockConfiguration.NOW.toString()));

    mvc.perform(as(MANAGER_CENTRO, get(HOTEL_RULES)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].allowedTypes", contains("E_SCOOTER")));
    assertThat(storedRules()).isEqualTo(3);
  }

  @Requirement("RIA-3823")
  @Test
  void shouldLetAdminUpdateAllowedTypesForAnyHotel() throws Exception {
    mvc.perform(as(ADMIN, update(MARES_PRAIA, "{\"allowedTypes\": [\"E_BIKE\"]}")))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.hotelId").value(MARES_PRAIA.toString()))
        .andExpect(jsonPath("$.allowedTypes", contains("E_BIKE")));

    mvc.perform(as(ADMIN, update(MARES_PRAIA, "{\"allowedTypes\": [\"E_BIKE\", \"E_SCOOTER\"]}")))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.allowedTypes", contains("E_BIKE", "E_SCOOTER")));
    assertThat(storedRules()).isEqualTo(3);
  }

  @Requirement("RIA-3823")
  @Test
  void shouldRefuseHotelManagerUpdatingAnotherHotelWith403() throws Exception {
    mvc.perform(as(MANAGER_CENTRO, update(MARES_PRAIA, "{\"allowedTypes\": [\"E_BIKE\"]}")))
        .andExpect(status().isForbidden())
        .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON))
        .andExpect(jsonPath("$.title").value("Hotel rule forbidden"));

    assertThat(storedRules()).isEqualTo(3);
  }

  @Requirement("RIA-3823")
  @Test
  void shouldAnswer404ForUnknownHotel() throws Exception {
    var unknownHotel = UUID.randomUUID();
    mvc.perform(as(ADMIN, update(unknownHotel, "{\"allowedTypes\": [\"E_BIKE\"]}")))
        .andExpect(status().isNotFound())
        .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON))
        .andExpect(jsonPath("$.title").value("Hotel not found"));

    assertThat(storedRules()).isEqualTo(3);
  }

  @Requirement("RIA-3823")
  @ParameterizedTest(name = "invalid body {0} is refused with 400")
  @ValueSource(strings = {"{\"allowedTypes\": []}", "{}", "{\"allowedTypes\": null}"})
  void shouldRefuseEmptyOrMissingAllowedTypes(String json) throws Exception {
    mvc.perform(as(ADMIN, update(MARES_CENTRO, json)))
        .andExpect(status().isBadRequest())
        .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON))
        .andExpect(jsonPath("$.title").value("Invalid rule of use"))
        .andExpect(jsonPath("$['invalid-params'][*].name", hasItem("allowedTypes")));

    assertThat(storedRules()).isEqualTo(3);
  }

  @Requirement("RIA-3823")
  @ParameterizedTest(name = "unreadable body {0} is refused with 400")
  @ValueSource(strings = {"{\"allowedTypes\": [\"SKATEBOARD\"]}", "not json"})
  void shouldRefuseUnknownTypeOrMalformedJson(String json) throws Exception {
    mvc.perform(as(ADMIN, update(MARES_CENTRO, json)))
        .andExpect(status().isBadRequest())
        .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON))
        .andExpect(jsonPath("$.title").value("Invalid rule of use"));

    assertThat(storedRules()).isEqualTo(3);
  }

  @Requirement("RIA-3823")
  @ParameterizedTest(name = "the role {0} cannot read or update hotel vehicle type rules")
  @ValueSource(strings = {"GUEST", "OPERATOR", "TECHNICIAN"})
  void shouldRefuseOtherRolesWith403(String role) throws Exception {
    mvc.perform(as(role, get(HOTEL_RULES))).andExpect(status().isForbidden());
    mvc.perform(as(role, update(MARES_CENTRO, "{\"allowedTypes\": [\"E_BIKE\"]}")))
        .andExpect(status().isForbidden());

    assertThat(storedRules()).isEqualTo(3);
  }

  @Requirement("RIA-3823")
  @Test
  void shouldRefuseRequestsWithoutTokenWith401() throws Exception {
    mvc.perform(as(null, get(HOTEL_RULES))).andExpect(status().isUnauthorized());
    mvc.perform(as(null, update(MARES_CENTRO, "{\"allowedTypes\": [\"E_BIKE\"]}")))
        .andExpect(status().isUnauthorized());
  }
}
