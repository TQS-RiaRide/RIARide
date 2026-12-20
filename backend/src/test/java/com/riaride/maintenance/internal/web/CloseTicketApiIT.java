package com.riaride.maintenance.internal.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.riaride.FixedClockConfiguration;
import com.riaride.IntegrationTest;
import com.riaride.TestRows;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.hamcrest.Matchers;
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

// Integration test (Failsafe): POST /api/v1/tickets/{id}/close (RIA-94) through the real security
// filter chain, with PostgreSQL in Testcontainers and a fixed clock. Only the JwtDecoder is
// replaced. The technician is the token's subject. Checks run in the order 401/403 (role), 400,
// 404, 403 (not the assigned technician), 409; every error is a problem detail that leaves the
// ticket and the bike as they were and never repeats an id.
@IntegrationTest
class CloseTicketApiIT {

  private static final String PROBLEM_JSON = "application/problem+json";
  private static final Instant OPENED_AT = Instant.parse("2026-11-30T08:00:00Z");
  private static final Instant ASSIGNED_AT = Instant.parse("2026-11-30T08:30:00Z");
  private static final Instant FIRST_RESOLVED_AT = Instant.parse("2026-11-30T09:15:00Z");
  private static final UUID HUB = UUID.fromString("00000000-0000-0000-0000-00000000a094");

  // Keycloak user ids (token subjects) of the RodaLeve technicians Bruno Costa and Carla Dias.
  private static final String BRUNO = "3f2b8c1e-5d4a-4e6f-9a7b-1c2d3e4f5a6b";
  private static final String CARLA = "8a9b0c1d-2e3f-4a5b-8c6d-7e8f9a0b1c2d";

  @Autowired private MockMvc mvc;

  @Autowired private JdbcTemplate jdbc;

  @Autowired private JwtDecoder jwtDecoder;

  private UUID bike;

  @BeforeEach
  void seedHubAndBikeInMaintenance() {
    removeTicketsVehiclesAndHub();
    jdbc.update(
        """
        insert into hub (id, name, kind, hotel_id, latitude, longitude, capacity)
        values (?, 'Salinas – RIA-94 test hub', 'TOURIST_SPOT', null, 40.63, -8.66, 10)
        """,
        HUB);
    bike = UUID.randomUUID();
    jdbc.update(
        """
        insert into vehicle (id, code, type, status, hub_id, battery_pct)
        values (?, 'RIA94-901', 'E_BIKE', 'MAINTENANCE', ?, 80)
        """,
        bike,
        HUB);
    for (var role : List.of("GUEST", "OPERATOR", "ADMIN", "HOTEL_MANAGER")) {
      when(role, jwt(role, UUID.randomUUID().toString()));
    }
    when("BRUNO", jwt("TECHNICIAN", BRUNO));
    when("CARLA", jwt("TECHNICIAN", CARLA));
  }

  private void when(String token, Jwt jwt) {
    org.mockito.Mockito.when(jwtDecoder.decode(token)).thenReturn(jwt);
  }

  @AfterEach
  void removeTicketsVehiclesAndHub() {
    jdbc.update(
        """
        delete from maintenance_ticket
        where vehicle_id in (select id from vehicle where code like 'RIA94-%')
        """);
    jdbc.update("delete from vehicle where code like 'RIA94-%'");
    jdbc.update("delete from hub where id = ?", HUB);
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

  // A ticket for the test bike, open or closed, assigned to the technician or to nobody.
  private UUID ticket(String technicianId, Instant resolvedAt) {
    var id = UUID.randomUUID();
    jdbc.update(
        """
        insert into maintenance_ticket
            (id, vehicle_id, source, status, description, opened_at, sla_due_at, technician_id,
             assigned_at, resolved_at)
        values (?, ?, 'OPERATOR', ?, 'Chain keeps slipping', ?, ?, ?, ?, ?)
        """,
        id,
        bike,
        resolvedAt == null ? "OPEN" : "CLOSED",
        Timestamp.from(OPENED_AT),
        Timestamp.from(OPENED_AT.plus(Duration.ofHours(24))),
        technicianId,
        technicianId == null ? null : Timestamp.from(ASSIGNED_AT),
        resolvedAt == null ? null : Timestamp.from(resolvedAt));
    return id;
  }

  private Map<String, Object> stored(UUID ticketId) {
    return jdbc.queryForMap(
        "select status, opened_at, resolved_at from maintenance_ticket where id = ?", ticketId);
  }

  private String bikeStatus() {
    return jdbc.queryForObject("select status from vehicle where id = ?", String.class, bike);
  }

  private ResultActions close(String token, Object ticketId) throws Exception {
    var request = post("/api/v1/tickets/{id}/close", ticketId);
    if (token != null) {
      request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
    }
    return mvc.perform(request);
  }

  private static void expectAProblem(ResultActions response, int status, String... hidden)
      throws Exception {
    response
        .andExpect(status().is(status))
        .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON))
        .andExpect(jsonPath("$.status").value(status));
    for (var value : hidden) {
      response.andExpect(jsonPath("$.detail").value(Matchers.not(Matchers.containsString(value))));
    }
  }

  @Requirement("RIA-94")
  @Test
  void shouldCloseTheTicketOfTheAssignedTechnicianAndMakeTheBikeAvailable() throws Exception {
    var ticketId = ticket(BRUNO, null);

    close("BRUNO", ticketId)
        .andExpect(status().isOk())
        .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
        .andExpect(jsonPath("$.id").value(ticketId.toString()))
        .andExpect(jsonPath("$.vehicleCode").value("RIA94-901"))
        .andExpect(jsonPath("$.status").value("CLOSED"))
        .andExpect(jsonPath("$.openedAt").value("2026-11-30T08:00:00Z"))
        .andExpect(jsonPath("$.technicianId").value(BRUNO))
        .andExpect(jsonPath("$.assignedAt").value("2026-11-30T08:30:00Z"))
        .andExpect(jsonPath("$.resolvedAt").value("2026-11-30T10:00:00Z"))
        .andExpect(jsonPath("$.vehicleStatus").value("AVAILABLE"))
        .andExpect(jsonPath("$.maintenancePending").value(false));

    assertThat(stored(ticketId))
        .containsEntry("status", "CLOSED")
        .containsEntry("resolved_at", Timestamp.from(FixedClockConfiguration.NOW));
    var openedAt = ((Timestamp) stored(ticketId).get("opened_at")).toInstant();
    var resolvedAt = ((Timestamp) stored(ticketId).get("resolved_at")).toInstant();
    assertThat(java.time.Duration.between(openedAt, resolvedAt))
        .isEqualTo(java.time.Duration.ofHours(2));
    assertThat(bikeStatus()).isEqualTo("AVAILABLE");
  }

  // An operator took the bike out of service (RIA-91) before its ticket was opened: the close
  // succeeds, but the bike stays in maintenance until the operator activates it.
  @Requirement("RIA-94")
  @Test
  void shouldCloseTheTicketButKeepABikeTheOperatorDeactivatedInMaintenance() throws Exception {
    jdbc.update("update vehicle set deactivated_by_operator = true where id = ?", bike);
    var ticketId = ticket(BRUNO, null);

    close("BRUNO", ticketId)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("CLOSED"))
        .andExpect(jsonPath("$.vehicleStatus").value("MAINTENANCE"));

    assertThat(stored(ticketId)).containsEntry("status", "CLOSED");
    assertThat(bikeStatus()).isEqualTo("MAINTENANCE");
  }

  // RIA-114: damage attributed to the guest of the pass a ticket is linked to.

  private ResultActions closeWithBody(String token, Object ticketId, String body) throws Exception {
    return mvc.perform(
        post("/api/v1/tickets/{id}/close", ticketId)
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
            .contentType(MediaType.APPLICATION_JSON)
            .content(body));
  }

  private void linkToAPass(UUID ticketId) {
    jdbc.update(
        "update maintenance_ticket set trip_id = ?, pass_id = ? where id = ?",
        UUID.randomUUID(),
        UUID.randomUUID(),
        ticketId);
  }

  @Requirement("RIA-114")
  @Test
  void shouldShowWhetherTheTicketIsLinkedToAGuestAndNoDamageByDefault() throws Exception {
    var ticketId = ticket(BRUNO, null);
    linkToAPass(ticketId);

    close("BRUNO", ticketId)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.linkedToGuest").value(true))
        .andExpect(jsonPath("$.damageAttributedToGuest").value(false));

    assertThat(
            jdbc.queryForObject(
                "select damage_attributed from maintenance_ticket where id = ?",
                Boolean.class,
                ticketId))
        .isFalse();
  }

  @Requirement("RIA-114")
  @Test
  void shouldRefuseDamageOnATicketLinkedToNoGuestWith400AndKeepItOpen() throws Exception {
    var ticketId = ticket(BRUNO, null);

    var response = closeWithBody("BRUNO", ticketId, "{\"damageAttributedToGuest\": true}");

    expectAProblem(response, 400);
    response.andExpect(jsonPath("$.invalid-params[0].name").value("damageAttributedToGuest"));
    assertThat(stored(ticketId)).containsEntry("status", "OPEN");
    assertThat(bikeStatus()).isEqualTo("MAINTENANCE");
  }

  @Requirement("RIA-114")
  @Test
  void shouldRefuseDamageWhenPassDepositIsAlreadyRefundedWith409AndRollBack() throws Exception {
    var stayCode = "CT" + UUID.randomUUID().toString().substring(0, 6).toUpperCase();
    var guestId =
        TestRows.guest(jdbc, stayCode, "close-ticket-" + UUID.randomUUID() + "@test.invalid");
    var stayId = jdbc.queryForObject("select stay_id from guest where id = ?", UUID.class, guestId);
    var passId = TestRows.pass(jdbc, guestId, "CLOSED");
    jdbc.update(
        "update pass set deposit_status = 'REFUNDED', deposit_refunded_cents = 5000 where id = ?",
        passId);
    var ticketId = ticket(BRUNO, null);
    jdbc.update(
        "update maintenance_ticket set trip_id = ?, pass_id = ? where id = ?",
        UUID.randomUUID(),
        passId,
        ticketId);
    try {
      var response = closeWithBody("BRUNO", ticketId, "{\"damageAttributedToGuest\": true}");

      expectAProblem(response, 409, ticketId.toString(), passId.toString());
      assertThat(stored(ticketId))
          .containsEntry("status", "OPEN")
          .containsEntry("resolved_at", null);
      assertThat(bikeStatus()).isEqualTo("MAINTENANCE");
      assertThat(
              jdbc.queryForMap(
                  "select deposit_status, damage_attributed from pass where id = ?", passId))
          .containsEntry("deposit_status", "REFUNDED")
          .containsEntry("damage_attributed", false);
    } finally {
      jdbc.update("delete from maintenance_ticket where id = ?", ticketId);
      jdbc.update("delete from pass where id = ?", passId);
      jdbc.update("delete from guest where id = ?", guestId);
      jdbc.update("delete from stay where id = ?", stayId);
    }
  }

  @Requirement("RIA-94")
  @Test
  void shouldRefuseATechnicianWhoIsNotAssignedWith403() throws Exception {
    var ticketId = ticket(BRUNO, null);

    expectAProblem(close("CARLA", ticketId), 403, ticketId.toString(), CARLA, BRUNO);

    assertThat(stored(ticketId)).containsEntry("status", "OPEN").containsEntry("resolved_at", null);
    assertThat(bikeStatus()).isEqualTo("MAINTENANCE");
  }

  @Requirement("RIA-94")
  @Test
  void shouldRefuseToCloseATicketAssignedToNobodyWith403() throws Exception {
    var ticketId = ticket(null, null);

    expectAProblem(close("BRUNO", ticketId), 403, ticketId.toString());

    assertThat(stored(ticketId)).containsEntry("status", "OPEN");
    assertThat(bikeStatus()).isEqualTo("MAINTENANCE");
  }

  // The first close keeps its resolution time, which the time-to-repair KPI uses.
  @Requirement("RIA-94")
  @Test
  void shouldRefuseASecondCloseWith409AndKeepTheFirstResolutionTime() throws Exception {
    var ticketId = ticket(BRUNO, FIRST_RESOLVED_AT);

    expectAProblem(close("BRUNO", ticketId), 409, ticketId.toString());

    assertThat(stored(ticketId)).containsEntry("resolved_at", Timestamp.from(FIRST_RESOLVED_AT));
  }

  @Requirement("RIA-94")
  @Test
  void shouldAnswer404ForATicketIdThatNamesNoTicket() throws Exception {
    var unknown = UUID.randomUUID();

    expectAProblem(close("BRUNO", unknown), 404, unknown.toString());
  }

  @Requirement("RIA-94")
  @Test
  void shouldAnswer400ForATicketIdThatIsNotAUuid() throws Exception {
    expectAProblem(close("BRUNO", "not-a-ticket"), 400, "not-a-ticket");
  }

  // Product Owner (PR #84 review): technicians bring bikes back into service; this endpoint is
  // theirs alone.
  @Requirement("RIA-94")
  @ParameterizedTest
  @ValueSource(strings = {"OPERATOR", "ADMIN", "GUEST", "HOTEL_MANAGER"})
  void shouldRefuseEveryRoleButTechnicianWith403(String role) throws Exception {
    var ticketId = ticket(BRUNO, null);

    close(role, ticketId).andExpect(status().isForbidden());

    assertThat(stored(ticketId)).containsEntry("status", "OPEN");
    assertThat(bikeStatus()).isEqualTo("MAINTENANCE");
  }

  @Requirement("RIA-94")
  @Test
  void shouldRefuseACallerWithoutATokenWith401() throws Exception {
    var ticketId = ticket(BRUNO, null);

    close(null, ticketId).andExpect(status().isUnauthorized());

    assertThat(stored(ticketId)).containsEntry("status", "OPEN");
  }
}
