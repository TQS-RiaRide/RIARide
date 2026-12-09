package com.riaride.maintenance.internal.web;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.riaride.FixedClockConfiguration;
import com.riaride.TestcontainersConfiguration;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

// Integration test (Failsafe): GET /api/v1/fleet-dashboard, the operator's fleet dashboard
// (RIA-120), through the real security filter chain, with PostgreSQL in Testcontainers and the
// fixed clock. Only the JwtDecoder is replaced. It shares the Spring context and the database with
// other tests, so it clears tickets, bikes and hubs before and after each test. The 401 and 403
// cases are in RoleAccessMatrixIT.
@SpringBootTest
@AutoConfigureMockMvc
@Import({TestcontainersConfiguration.class, FixedClockConfiguration.class})
class FleetDashboardApiIT {

  private static final Instant NOW = FixedClockConfiguration.NOW;
  private static final String MARES_CENTRO = "00000000-0000-0000-0000-000000000001";
  private static final String MARES_PRAIA = "00000000-0000-0000-0000-000000000002";

  // Keycloak user id of the RodaLeve technician Bruno Costa, who closed the closed ticket.
  private static final String TECHNICIAN = "3f2b8c1e-5d4a-4e6f-9a7b-1c2d3e4f5a6b";

  @Autowired private MockMvc mvc;

  @Autowired private JdbcTemplate jdbc;

  @MockitoBean private JwtDecoder jwtDecoder;

  private UUID centro;

  @BeforeEach
  void clearAndAuthenticate() {
    clear();
    for (var role : List.of("OPERATOR", "ADMIN")) {
      when(jwtDecoder.decode(role)).thenReturn(jwt(role));
    }
  }

  @AfterEach
  void clear() {
    jdbc.update("delete from maintenance_ticket");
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

  private UUID hub(String name, String kind, String hotelId, int capacity) {
    var id = UUID.randomUUID();
    jdbc.update(
        """
        insert into hub (id, name, kind, hotel_id, latitude, longitude, capacity)
        values (?, ?, ?, ?::uuid, 40.64, -8.65, ?)
        """,
        id,
        name,
        kind,
        hotelId,
        capacity);
    return id;
  }

  private UUID bike(String code, String status, UUID hub) {
    var id = UUID.randomUUID();
    jdbc.update(
        """
        insert into vehicle (id, code, type, status, hub_id, battery_pct)
        values (?, ?, 'E_BIKE', ?, ?, 80)
        """,
        id,
        code,
        status,
        hub);
    return id;
  }

  private void ticket(UUID vehicle, String status, Duration slaDueIn) {
    var closed = status.equals("CLOSED");
    jdbc.update(
        """
        insert into maintenance_ticket
            (id, vehicle_id, source, status, description, opened_at, sla_due_at, technician_id,
             assigned_at, resolved_at)
        values (?, ?, 'OPERATOR', ?, 'Display does not turn on', ?, ?, ?, ?, ?)
        """,
        UUID.randomUUID(),
        vehicle,
        status,
        Timestamp.from(NOW),
        Timestamp.from(NOW.plus(slaDueIn)),
        closed ? TECHNICIAN : null,
        closed ? Timestamp.from(NOW) : null,
        closed ? Timestamp.from(NOW) : null);
  }

  private void seed() {
    centro = hub("Marés Centro", "HOTEL", MARES_CENTRO, 10);
    for (var i = 0; i < 10; i++) {
      bike("EB-60" + i + "0", "AVAILABLE", centro);
    }
    var praia = hub("Marés Praia", "HOTEL", MARES_PRAIA, 10);
    var eb601 = bike("EB-601", "MAINTENANCE", praia);
    var eb602 = bike("EB-602", "MAINTENANCE", praia);
    var miradouro = hub("Salinas Miradouro", "TOURIST_SPOT", null, 10);
    var eb610 = bike("EB-610", "AVAILABLE", miradouro);
    ticket(eb601, "OPEN", Duration.ofHours(1));
    ticket(eb602, "OPEN", Duration.ofHours(2));
    ticket(eb610, "CLOSED", Duration.ofHours(3));
    bike("EB-620", "IN_USE", null);
    bike("EB-630", "RETIRED", null);
  }

  private ResultActions dashboard(String token) throws Exception {
    return mvc.perform(
        get("/api/v1/fleet-dashboard").header(HttpHeaders.AUTHORIZATION, "Bearer " + token));
  }

  private static String hubField(String name, String field) {
    return "$.hubs[?(@.name == '" + name + "')]." + field;
  }

  @Requirement("RIA-120")
  @Test
  void shouldAggregateHubOccupancyAndOpenTickets() throws Exception {
    seed();

    dashboard("OPERATOR")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.hubs.length()").value(3))
        .andExpect(jsonPath(hubField("Marés Centro", "dockedBikes")).value(10))
        .andExpect(jsonPath(hubField("Marés Centro", "capacity")).value(10))
        .andExpect(jsonPath(hubField("Marés Centro", "freeSlots")).value(0))
        .andExpect(jsonPath(hubField("Marés Centro", "occupancy")).value("FULL"))
        .andExpect(jsonPath(hubField("Marés Praia", "dockedBikes")).value(2))
        .andExpect(jsonPath(hubField("Marés Praia", "capacity")).value(10))
        .andExpect(jsonPath(hubField("Marés Praia", "occupancy")).value("ALMOST_EMPTY"))
        .andExpect(jsonPath(hubField("Salinas Miradouro", "dockedBikes")).value(1))
        .andExpect(jsonPath(hubField("Salinas Miradouro", "occupancy")).value("ALMOST_EMPTY"))
        .andExpect(
            jsonPath(hubField("Salinas Miradouro", "hotel"))
                .value(org.hamcrest.Matchers.contains((Object) null)))
        .andExpect(jsonPath("$.openTickets[*].vehicleCode").value(List.of("EB-601", "EB-602")));
  }

  @Requirement("RIA-120")
  @Test
  void shouldCountABikeInMaintenanceAsTakingItsSlot() throws Exception {
    seed();

    dashboard("OPERATOR")
        .andExpect(status().isOk())
        .andExpect(jsonPath(hubField("Marés Praia", "dockedBikes")).value(2));
  }

  @Requirement("RIA-120")
  @Test
  void shouldShowFullHubWhenCapacityWasLoweredBelowItsBikes() throws Exception {
    seed();
    jdbc.update("update hub set capacity = 8 where id = ?", centro);

    dashboard("OPERATOR")
        .andExpect(status().isOk())
        .andExpect(jsonPath(hubField("Marés Centro", "dockedBikes")).value(10))
        .andExpect(jsonPath(hubField("Marés Centro", "freeSlots")).value(0))
        .andExpect(jsonPath(hubField("Marés Centro", "occupancy")).value("FULL"));
  }

  @Requirement("RIA-120")
  @Test
  void shouldReturnEmptyListsWhenThereAreNoHubsOrTickets() throws Exception {
    dashboard("OPERATOR")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.hubs").isEmpty())
        .andExpect(jsonPath("$.openTickets").isEmpty());
  }

  @Requirement("RIA-120")
  @Test
  void shouldLetAnAdminOpenTheDashboard() throws Exception {
    dashboard("ADMIN").andExpect(status().isOk());
  }
}
