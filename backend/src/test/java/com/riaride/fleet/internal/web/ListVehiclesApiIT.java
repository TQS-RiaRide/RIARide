package com.riaride.fleet.internal.web;

import static org.hamcrest.Matchers.contains;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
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
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.web.servlet.MockMvc;

// Integration test (Failsafe): GET /api/v1/vehicles (RIA-1139) through the real security filter
// chain, with PostgreSQL in Testcontainers and only the JwtDecoder replaced. A bike in use and a
// retired bike are at no hub, and the operator still sees them.
@IntegrationTest
class ListVehiclesApiIT {

  private static final UUID HUB = UUID.fromString("00000000-0000-0000-0000-00000000a113");

  @Autowired private MockMvc mvc;

  @Autowired private JdbcTemplate jdbc;

  @Autowired private JwtDecoder jwtDecoder;

  @BeforeEach
  void seedVehiclesWithAndWithoutAHub() {
    removeVehiclesAndHubs();
    jdbc.update(
        """
        insert into hub (id, name, kind, hotel_id, latitude, longitude, capacity)
        values (?, 'Cais da Ria', 'TOURIST_SPOT', null, 40.64, -8.65, 6)
        """,
        HUB);
    insertVehicle("EB-1139-C", "RETIRED", null, null);
    insertVehicle("EB-1139-A", "AVAILABLE", HUB, 80);
    insertVehicle("EB-1139-B", "IN_USE", null, 55);
    for (var role : List.of("OPERATOR", "ADMIN", "GUEST")) {
      when(jwtDecoder.decode(role)).thenReturn(jwt(role));
    }
  }

  // The hub table is shared with other tests that delete hubs, so no vehicle is left behind.
  @AfterEach
  void removeVehiclesAndHubs() {
    jdbc.update("delete from vehicle");
    jdbc.update("delete from hub where id = ?", HUB);
  }

  private void insertVehicle(String code, String status, UUID hubId, Integer batteryPct) {
    jdbc.update(
        """
        insert into vehicle (id, code, type, status, hub_id, battery_pct, last_telemetry_at)
        values (?, ?, 'E_BIKE', ?, ?, ?, ?)
        """,
        UUID.randomUUID(),
        code,
        status,
        hubId,
        batteryPct,
        batteryPct == null ? null : java.sql.Timestamp.from(Instant.parse("2026-11-30T10:00:00Z")));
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

  @Requirement("RIA-120")
  @ParameterizedTest
  @ValueSource(strings = {"OPERATOR", "ADMIN"})
  void shouldListEveryRegisteredVehicleByCode(String role) throws Exception {
    mvc.perform(get("/api/v1/vehicles").header(HttpHeaders.AUTHORIZATION, "Bearer " + role))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[*].code").value(contains("EB-1139-A", "EB-1139-B", "EB-1139-C")))
        .andExpect(jsonPath("$[0].id").isString())
        .andExpect(jsonPath("$[0].hubId").value(HUB.toString()))
        .andExpect(jsonPath("$[0].batteryPct").value(80))
        .andExpect(jsonPath("$[0].bookable").value(true))
        .andExpect(jsonPath("$[1].status").value("IN_USE"))
        .andExpect(jsonPath("$[1].hubId").doesNotExist())
        .andExpect(jsonPath("$[1].batteryPct").value(55))
        .andExpect(jsonPath("$[2].status").value("RETIRED"))
        .andExpect(jsonPath("$[2].hubId").doesNotExist())
        .andExpect(jsonPath("$[2].batteryPct").doesNotExist());
  }

  // RIA-1135: the operator sees each bike's lock state, the hub it reports and when it last
  // reported. #221 review: this list is for operators and admins only, so guests never get it.
  @Requirement("RIA-58")
  @Test
  void shouldShowTheLatestReadingOfEachVehicle() throws Exception {
    var elsewhere = UUID.fromString("00000000-0000-0000-0000-00000000c135");
    jdbc.update(
        "update vehicle set lock_state = 'LOCKED', reported_hub_id = ? where code = 'EB-1139-A'",
        elsewhere);
    jdbc.update("update vehicle set lock_state = 'UNLOCKED' where code = 'EB-1139-B'");

    mvc.perform(get("/api/v1/vehicles").header(HttpHeaders.AUTHORIZATION, "Bearer OPERATOR"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].lockState").value("LOCKED"))
        .andExpect(jsonPath("$[0].reportedHubId").value(elsewhere.toString()))
        .andExpect(jsonPath("$[0].lastTelemetryAt").value("2026-11-30T10:00:00Z"))
        .andExpect(jsonPath("$[0].bookable").value(false))
        .andExpect(jsonPath("$[1].lockState").value("UNLOCKED"))
        .andExpect(jsonPath("$[1].reportedHubId").doesNotExist())
        .andExpect(jsonPath("$[2].lockState").doesNotExist())
        .andExpect(jsonPath("$[2].lastTelemetryAt").doesNotExist());
  }

  @Requirement("RIA-120")
  @Test
  void shouldRefuseAGuest() throws Exception {
    mvc.perform(get("/api/v1/vehicles").header(HttpHeaders.AUTHORIZATION, "Bearer GUEST"))
        .andExpect(status().isForbidden());
  }
}
