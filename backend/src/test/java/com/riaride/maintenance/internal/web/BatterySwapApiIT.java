package com.riaride.maintenance.internal.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.riaride.FixedClockConfiguration;
import com.riaride.IntegrationTest;
import java.sql.Timestamp;
import java.time.Duration;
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
import org.springframework.test.web.servlet.ResultActions;

// Integration test (Failsafe): POST /api/v1/tickets/{id}/battery-swap and opening battery tickets
// (RIA-3822) through the real security filter chain with PostgreSQL in Testcontainers.
@IntegrationTest
class BatterySwapApiIT {

  private static final String PROBLEM_JSON = "application/problem+json";
  private static final Instant OPENED_AT = Instant.parse("2026-11-30T08:00:00Z");
  private static final Instant ASSIGNED_AT = Instant.parse("2026-11-30T08:30:00Z");
  private static final UUID HUB = UUID.fromString("00000000-0000-0000-0000-0000000a3822");
  private static final String BRUNO = "3f2b8c1e-5d4a-4e6f-9a7b-1c2d3e4f5a6b";
  private static final String CARLA = "8a9b0c1d-2e3f-4a5b-8c6d-7e8f9a0b1c2d";

  @Autowired private MockMvc mvc;

  @Autowired private JdbcTemplate jdbc;

  @Autowired private JwtDecoder jwtDecoder;

  private UUID bike;

  @BeforeEach
  void seedHubAndLowBatteryBike() {
    cleanup();
    jdbc.update(
        """
        insert into hub (id, name, kind, hotel_id, latitude, longitude, capacity)
        values (?, 'Salinas – RIA-3822 test hub', 'TOURIST_SPOT', null, 40.63, -8.66, 10)
        """,
        HUB);
    bike = UUID.randomUUID();
    jdbc.update(
        """
        insert into vehicle (id, code, type, status, hub_id, battery_pct)
        values (?, 'RIA3822-1', 'E_BIKE', 'MAINTENANCE', ?, 15)
        """,
        bike,
        HUB);
    for (var role : List.of("GUEST", "OPERATOR", "ADMIN", "HOTEL_MANAGER")) {
      when(role, jwt(role, UUID.randomUUID().toString()));
    }
    when("BRUNO", jwt("TECHNICIAN", BRUNO));
    when("CARLA", jwt("TECHNICIAN", CARLA));
  }

  @AfterEach
  void cleanup() {
    jdbc.update(
        """
        delete from maintenance_ticket
        where vehicle_id in (select id from vehicle where code like 'RIA3822-%')
        """);
    jdbc.update("delete from vehicle where code like 'RIA3822-%'");
    jdbc.update("delete from hub where id = ?", HUB);
  }

  private void when(String token, Jwt jwt) {
    org.mockito.Mockito.when(jwtDecoder.decode(token)).thenReturn(jwt);
  }

  private static Jwt jwt(String role, String subject) {
    return Jwt.withTokenValue(role)
        .header("alg", "RS256")
        .subject(subject)
        .issuedAt(Instant.now())
        .expiresAt(Instant.now().plusSeconds(300))
        .claim("realm_access", Map.of("roles", List.of(role)))
        .build();
  }

  private UUID ticket(String faultCode, String technicianId, Instant resolvedAt) {
    var id = UUID.randomUUID();
    jdbc.update(
        """
        insert into maintenance_ticket
            (id, vehicle_id, source, status, description, fault_code, opened_at, sla_due_at,
             technician_id, assigned_at, resolved_at)
        values (?, ?, 'OPERATOR', ?, 'Low battery', ?, ?, ?, ?, ?, ?)
        """,
        id,
        bike,
        resolvedAt == null ? "OPEN" : "CLOSED",
        faultCode,
        Timestamp.from(OPENED_AT),
        Timestamp.from(OPENED_AT.plus(Duration.ofHours(24))),
        technicianId,
        technicianId == null ? null : Timestamp.from(ASSIGNED_AT),
        resolvedAt == null ? null : Timestamp.from(resolvedAt));
    return id;
  }

  private ResultActions postSwap(String token, Object id, String body) throws Exception {
    var request =
        post("/api/v1/tickets/{id}/battery-swap", id)
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
            .contentType(MediaType.APPLICATION_JSON);
    if (body != null) {
      request = request.content(body);
    }
    return mvc.perform(request);
  }

  @Requirement("RIA-3822")
  @Test
  void shouldRecordBatterySwapSetBatteryTo100AndReturnBikeToAvailable() throws Exception {
    var ticketId = ticket("BATTERY", BRUNO, null);

    postSwap("BRUNO", ticketId, "{\"resolutionNote\": \"Installed pack #42\"}")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("CLOSED"))
        .andExpect(jsonPath("$.faultCode").value("BATTERY"))
        .andExpect(jsonPath("$.batterySwapped").value(true))
        .andExpect(jsonPath("$.resolutionNote").value("Installed pack #42"))
        .andExpect(jsonPath("$.vehicleStatus").value("AVAILABLE"))
        .andExpect(jsonPath("$.resolvedAt").value(FixedClockConfiguration.NOW.toString()));

    assertThat(
            jdbc.queryForObject(
                "select battery_pct from vehicle where id = ?", Integer.class, bike))
        .isEqualTo(100);
    assertThat(jdbc.queryForObject("select status from vehicle where id = ?", String.class, bike))
        .isEqualTo("AVAILABLE");
  }

  @Requirement("RIA-3822")
  @Test
  void shouldRefuseSecondBatterySwapOnClosedTicketWith409AndKeepResolvedAt() throws Exception {
    var firstResolvedAt = FixedClockConfiguration.NOW.minusSeconds(3600);
    var ticketId = ticket("BATTERY", BRUNO, firstResolvedAt);

    postSwap("BRUNO", ticketId, "{\"resolutionNote\": \"Second swap\"}")
        .andExpect(status().isConflict())
        .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON));

    assertThat(
            jdbc.queryForObject(
                "select resolved_at from maintenance_ticket where id = ?",
                java.sql.Timestamp.class,
                ticketId))
        .isEqualTo(java.sql.Timestamp.from(firstResolvedAt));
  }

  @Requirement("RIA-3822")
  @Test
  void shouldRefuseBatterySwapOnNonBatteryTicketWith409() throws Exception {
    var ticketId = ticket(null, BRUNO, null);

    postSwap("BRUNO", ticketId, null)
        .andExpect(status().isConflict())
        .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON))
        .andExpect(jsonPath("$.title").value("Battery swap refused"));

    assertThat(
            jdbc.queryForObject(
                "select battery_pct from vehicle where id = ?", Integer.class, bike))
        .isEqualTo(15);
  }

  @Requirement("RIA-3822")
  @Test
  void shouldRefuseAnotherTechnicianWith403() throws Exception {
    var ticketId = ticket("BATTERY", BRUNO, null);

    postSwap("CARLA", ticketId, null)
        .andExpect(status().isForbidden())
        .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON));

    assertThat(
            jdbc.queryForObject(
                "select battery_pct from vehicle where id = ?", Integer.class, bike))
        .isEqualTo(15);
  }

  @Requirement("RIA-3822")
  @ParameterizedTest
  @ValueSource(strings = {"GUEST", "OPERATOR", "ADMIN", "HOTEL_MANAGER"})
  void shouldRefuseNonTechnicianRolesWith403(String role) throws Exception {
    var ticketId = ticket("BATTERY", BRUNO, null);

    postSwap(role, ticketId, null).andExpect(status().isForbidden());
  }

  @Requirement("RIA-3822")
  @Test
  void shouldRefuseInvalidUuidWith400() throws Exception {
    postSwap("BRUNO", "not-a-uuid", null)
        .andExpect(status().isBadRequest())
        .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON));
  }

  @Requirement("RIA-3822")
  @Test
  void shouldRefuseInvalidOperatorFaultCodeWhenOpeningTicketWith400() throws Exception {
    mvc.perform(
            post("/api/v1/tickets")
                .header(HttpHeaders.AUTHORIZATION, "Bearer OPERATOR")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    """
                    {"vehicleCode": "RIA3822-1", "description": "Battery low", "faultCode": "BAD"}
                    """))
        .andExpect(status().isBadRequest())
        .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON));
  }
}
