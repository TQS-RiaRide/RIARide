package com.riaride.fleet.internal.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.riaride.IntegrationTest;
import com.riaride.TestRows;
import com.riaride.fleet.HotelFleet;
import com.riaride.fleet.HotelHub;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

// Integration test (Failsafe): PUT and DELETE /api/v1/hubs/{id} (RIA-1149) through the real
// security filter chain, with PostgreSQL in Testcontainers. Only operators and admins change hubs.
// A removed hub leaves the network but stays stored, so past trips and the KPIs keep it.
@IntegrationTest
class EditHubApiIT {

  private static final String MARES_PRAIA = "00000000-0000-0000-0000-000000000002";
  private static final String OPERATOR = "OPERATOR";
  private static final String ADMIN = "ADMIN";

  @Autowired private MockMvc mvc;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private JwtDecoder jwtDecoder;
  @Autowired private HotelFleet hotelFleet;

  private UUID praia;
  private UUID spot;

  @BeforeEach
  void givenTokensAndHubs() {
    for (var role : List.of(OPERATOR, ADMIN, "GUEST", "TECHNICIAN", "HOTEL_MANAGER")) {
      when(jwtDecoder.decode(role)).thenReturn(jwt(role));
    }
    praia = TestRows.hotelHub(jdbc, "Marés Praia", MARES_PRAIA);
    spot = TestRows.touristSpot(jdbc, "Farol da Ria", 6);
  }

  @AfterEach
  void cleanUp() {
    jdbc.update("delete from route_stop");
    jdbc.update("delete from suggested_route");
    jdbc.update("delete from vehicle");
    jdbc.update("delete from hub");
  }

  private static Jwt jwt(String role) {
    return Jwt.withTokenValue(role)
        .header("alg", "RS256")
        .subject(UUID.randomUUID().toString())
        .issuedAt(Instant.now())
        .expiresAt(Instant.now().plusSeconds(300))
        .claim("realm_access", Map.of("roles", List.of(role)))
        .build();
  }

  private ResultActions send(String token, MockHttpServletRequestBuilder request) throws Exception {
    return mvc.perform(request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token));
  }

  private ResultActions change(UUID hubId, String json) throws Exception {
    return send(
        OPERATOR,
        put("/api/v1/hubs/{id}", hubId).contentType(MediaType.APPLICATION_JSON).content(json));
  }

  private static String details(String name) {
    return "{\"name\": \"" + name + "\", \"latitude\": 40.65, \"longitude\": -8.75}";
  }

  private ResultActions remove(UUID hubId) throws Exception {
    return send(OPERATOR, delete("/api/v1/hubs/{id}", hubId));
  }

  private String storedName(UUID hubId) {
    return jdbc.queryForObject("select name from hub where id = ?", String.class, hubId);
  }

  private boolean isRemoved(UUID hubId) {
    return jdbc.queryForObject(
        "select removed_at is not null from hub where id = ?", Boolean.class, hubId);
  }

  private void routeThrough(UUID hubId) {
    var route = UUID.randomUUID();
    jdbc.update(
        "insert into suggested_route (id, name, hotel_id, published_at)"
            + " values (?, 'Volta', ?::uuid, now())",
        route,
        MARES_PRAIA);
    var stops = List.of(praia, hubId, praia);
    for (var position = 0; position < stops.size(); position++) {
      jdbc.update(
          "insert into route_stop (route_id, position, hub_id) values (?, ?, ?)",
          route,
          position,
          stops.get(position));
    }
  }

  @Requirement("RIA-1149")
  @ParameterizedTest
  @ValueSource(strings = {OPERATOR, ADMIN})
  void shouldRenameAndMoveAHub(String role) throws Exception {
    TestRows.vehicle(jdbc, "EB-701", "AVAILABLE", praia);

    send(
            role,
            put("/api/v1/hubs/{id}", praia)
                .contentType(MediaType.APPLICATION_JSON)
                .content(details("Praia Norte")))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.id").value(praia.toString()))
        .andExpect(jsonPath("$.name").value("Praia Norte"))
        .andExpect(jsonPath("$.hotel").value("Marés Praia"))
        .andExpect(jsonPath("$.latitude").value(40.65))
        .andExpect(jsonPath("$.longitude").value(-8.75))
        .andExpect(jsonPath("$.dockedBikes").value(1))
        .andExpect(jsonPath("$.freeSlots").value(19));

    assertThat(storedName(praia)).isEqualTo("Praia Norte");
  }

  @Requirement("RIA-1149")
  @ParameterizedTest
  @CsvSource(
      delimiter = '|',
      value = {
        "{\"name\": \" \", \"latitude\": 40.65, \"longitude\": -8.75} | name",
        "{\"name\": \"Praia\", \"latitude\": 91, \"longitude\": -8.75} | latitude",
        "{\"name\": \"Praia\", \"longitude\": -8.75} | latitude",
        "{\"name\": \"Praia\", \"latitude\": 40.65} | longitude"
      })
  void shouldRefuseInvalidDetailsNamingTheField(String json, String field) throws Exception {
    change(praia, json)
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.invalid-params[*].name").value(hasItem(field)));

    assertThat(storedName(praia)).isEqualTo("Marés Praia");
  }

  @Requirement("RIA-1149")
  @Test
  void shouldRefuseTheNameOfAnotherHub() throws Exception {
    change(praia, details("Farol da Ria"))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.title").value("Hub name already in use"));
  }

  @Requirement("RIA-1149")
  @Test
  void shouldRemoveAnEmptyHubKeepingItsRow() throws Exception {
    remove(spot).andExpect(status().isNoContent());

    assertThat(isRemoved(spot)).isTrue();
    send(OPERATOR, get("/api/v1/hubs"))
        .andExpect(jsonPath("$[*].name").value(not(hasItem("Farol da Ria"))));
  }

  @Requirement("RIA-1149")
  @Test
  void shouldTreatARemovedHubAsUnknown() throws Exception {
    remove(spot).andExpect(status().isNoContent());

    remove(spot).andExpect(status().isNotFound());
    change(spot, details("Farol")).andExpect(status().isNotFound());
    send(OPERATOR, get("/api/v1/hubs/{id}/vehicles", spot)).andExpect(status().isNotFound());
    send(
            OPERATOR,
            post("/api/v1/hubs/{id}/vehicles", spot)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"code\": \"EB-702\", \"type\": \"E_BIKE\"}"))
        .andExpect(status().isNotFound());
    send(
            ADMIN,
            put("/api/v1/hubs/{id}/capacity", spot)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"capacity\": 4}"))
        .andExpect(status().isNotFound());
  }

  @Requirement("RIA-1149")
  @Test
  void shouldLetANewHubTakeTheNameOfARemovedOne() throws Exception {
    remove(spot).andExpect(status().isNoContent());

    change(praia, details("Farol da Ria")).andExpect(status().isOk());
  }

  @Requirement("RIA-1149")
  @Test
  void shouldKeepAHubWithABikeDocked() throws Exception {
    TestRows.vehicle(jdbc, "EB-703", "MAINTENANCE", spot);

    remove(spot)
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.title").value("Hub has bikes"));

    assertThat(isRemoved(spot)).isFalse();
  }

  @Requirement("RIA-1149")
  @Test
  void shouldKeepAHubOnASuggestedRoute() throws Exception {
    routeThrough(spot);

    remove(spot)
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.title").value("Hub on a route"));

    assertThat(isRemoved(spot)).isFalse();
  }

  @Requirement("RIA-1149")
  @Test
  void shouldRemoveAHubOnlyDeletedRoutesGoThrough() throws Exception {
    routeThrough(spot);
    jdbc.update("update suggested_route set removed_at = now()");

    remove(spot).andExpect(status().isNoContent());
  }

  // The KPIs count a trip for the hotel of the hub it started at (RIA-122), removed or not.
  @Requirement("RIA-1149")
  @Test
  void shouldStillCountARemovedHubForItsHotel() throws Exception {
    remove(praia).andExpect(status().isNoContent());

    assertThat(hotelFleet.hotelHubs()).contains(new HotelHub(praia, UUID.fromString(MARES_PRAIA)));
  }

  @Requirement("RIA-1149")
  @ParameterizedTest
  @ValueSource(strings = {"GUEST", "TECHNICIAN", "HOTEL_MANAGER"})
  void shouldRefuseOtherRoles(String role) throws Exception {
    send(role, delete("/api/v1/hubs/{id}", spot)).andExpect(status().isForbidden());
    send(
            role,
            put("/api/v1/hubs/{id}", spot)
                .contentType(MediaType.APPLICATION_JSON)
                .content(details("Outro")))
        .andExpect(status().isForbidden());

    assertThat(storedName(spot)).isEqualTo("Farol da Ria");
    assertThat(isRemoved(spot)).isFalse();
  }
}
