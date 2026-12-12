package com.riaride.maintenance.internal.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.jayway.jsonpath.JsonPath;
import com.riaride.FixedClockConfiguration;
import com.riaride.TestcontainersConfiguration;
import com.riaride.maintenance.internal.application.SlaBreachJob;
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
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

// Integration test (Failsafe): GET /api/v1/tickets, the tickets page's list of open tickets
// (RIA-95),
// through the real security filter chain, with PostgreSQL in Testcontainers and the fixed clock.
// Only the JwtDecoder is replaced. The out-of-SLA mark SlaBreachJob stores is returned as outOfSla
// and outOfSlaAt, on this list and on the other ticket answers. The database is shared with other
// tests, so the assertions only look at this test's bike.
@SpringBootTest
@AutoConfigureMockMvc
@Import({TestcontainersConfiguration.class, FixedClockConfiguration.class})
class TicketListApiIT {

  private static final Instant NOW = FixedClockConfiguration.NOW;
  private static final Duration SLA = Duration.ofHours(24);
  private static final UUID HUB = UUID.fromString("00000000-0000-0000-0000-00000000a095");
  private static final String CODE = "RIA95-911";

  // Keycloak user id (token subject) of the RodaLeve technician Bruno Costa.
  private static final String BRUNO = "3f2b8c1e-5d4a-4e6f-9a7b-1c2d3e4f5a6b";

  @Autowired private MockMvc mvc;

  @Autowired private JdbcTemplate jdbc;

  @Autowired private SlaBreachJob slaBreachJob;

  @MockitoBean private JwtDecoder jwtDecoder;

  private UUID bike;

  @BeforeEach
  void seedHubAndBikeInMaintenance() {
    removeTicketsVehiclesAndHub();
    jdbc.update(
        """
        insert into hub (id, name, kind, hotel_id, latitude, longitude, capacity)
        values (?, 'Centro – RIA-95 test hub', 'TOURIST_SPOT', null, 40.64, -8.65, 10)
        """,
        HUB);
    bike = UUID.randomUUID();
    jdbc.update(
        """
        insert into vehicle (id, code, type, status, hub_id, battery_pct)
        values (?, ?, 'E_BIKE', 'MAINTENANCE', ?, 80)
        """,
        bike,
        CODE,
        HUB);
    for (var role : List.of("GUEST", "OPERATOR", "ADMIN", "HOTEL_MANAGER")) {
      when(role, jwt(role, UUID.randomUUID().toString()));
    }
    when("BRUNO", jwt("TECHNICIAN", BRUNO));
  }

  private void when(String token, Jwt jwt) {
    org.mockito.Mockito.when(jwtDecoder.decode(token)).thenReturn(jwt);
  }

  @AfterEach
  void removeTicketsVehiclesAndHub() {
    jdbc.update(
        """
        delete from maintenance_ticket
        where vehicle_id in (select id from vehicle where code like 'RIA95-%')
        """);
    jdbc.update("delete from vehicle where code like 'RIA95-%'");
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

  // An open ticket for the test bike, opened this long before the fixed clock's now.
  private UUID openTicket(Duration ago, String technicianId) {
    var id = UUID.randomUUID();
    var openedAt = NOW.minus(ago);
    jdbc.update(
        """
        insert into maintenance_ticket
            (id, vehicle_id, source, status, description, opened_at, sla_due_at, technician_id,
             assigned_at)
        values (?, ?, 'OPERATOR', 'OPEN', 'Display does not turn on', ?, ?, ?, ?)
        """,
        id,
        bike,
        Timestamp.from(openedAt),
        Timestamp.from(openedAt.plus(SLA)),
        technicianId,
        technicianId == null ? null : Timestamp.from(openedAt.plusSeconds(60)));
    return id;
  }

  private ResultActions list(String token) throws Exception {
    var request = get("/api/v1/tickets");
    if (token != null) {
      request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
    }
    return mvc.perform(request);
  }

  private List<String> listedIdsOfTheTestBike() throws Exception {
    var body = list("OPERATOR").andReturn().getResponse().getContentAsString();
    return JsonPath.read(body, "$[?(@.vehicleCode == '" + CODE + "')].id");
  }

  @Requirement("RIA-95")
  @Test
  void shouldStoreAndReturnOutOfSlaFlag() throws Exception {
    var ticketId = openTicket(SLA.plusMinutes(1), null);

    slaBreachJob.markOverdue();

    assertThat(
            jdbc.queryForObject(
                "select out_of_sla_at from maintenance_ticket where id = ?",
                Timestamp.class,
                ticketId))
        .isEqualTo(Timestamp.from(NOW));
    list("OPERATOR")
        .andExpect(status().isOk())
        .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
        .andExpect(jsonPath("$[?(@.id == '%s')].outOfSla", ticketId).value(true))
        .andExpect(jsonPath("$[?(@.id == '%s')].outOfSlaAt", ticketId).value(NOW.toString()))
        .andExpect(jsonPath("$[?(@.id == '%s')].vehicleCode", ticketId).value(CODE))
        .andExpect(jsonPath("$[?(@.id == '%s')].status", ticketId).value("OPEN"));
  }

  @Requirement("RIA-95")
  @Test
  void shouldReturnTicketWithinDeadlineAsNotOutOfSla() throws Exception {
    var ticketId = openTicket(SLA.minusMinutes(1), null);

    slaBreachJob.markOverdue();

    list("OPERATOR")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[?(@.id == '%s')].outOfSla", ticketId).value(false))
        .andExpect(
            jsonPath("$[?(@.id == '%s')].outOfSlaAt", ticketId)
                .value(Matchers.contains(Matchers.nullValue())));
  }

  @Requirement("RIA-95")
  @Test
  void shouldListOnlyOpenTicketsEarliestDeadlineFirst() throws Exception {
    var later = openTicket(Duration.ofHours(1), null);
    var earlier = openTicket(Duration.ofHours(3), null);
    var closed = openTicket(Duration.ofHours(5), BRUNO);
    mvc.perform(
            post("/api/v1/tickets/{id}/close", closed)
                .header(HttpHeaders.AUTHORIZATION, "Bearer BRUNO"))
        .andExpect(status().isOk());

    assertThat(listedIdsOfTheTestBike()).containsExactly(earlier.toString(), later.toString());
  }

  @Requirement("RIA-95")
  @Test
  void shouldLetAnAdminListTheTickets() throws Exception {
    list("ADMIN").andExpect(status().isOk());
  }

  @Requirement("RIA-95")
  @ParameterizedTest
  @ValueSource(strings = {"BRUNO", "GUEST", "HOTEL_MANAGER"})
  void shouldRefuseOtherRoles(String token) throws Exception {
    list(token).andExpect(status().isForbidden());
  }

  @Requirement("RIA-95")
  @Test
  void shouldRefuseACallerWithoutAToken() throws Exception {
    list(null).andExpect(status().isUnauthorized());
  }

  @Requirement("RIA-95")
  @Test
  void shouldReturnTheMarkOnTheTechniciansOwnTickets() throws Exception {
    var ticketId = openTicket(SLA.plusHours(2), BRUNO);
    slaBreachJob.markOverdue();

    mvc.perform(
            get("/api/v1/tickets/assigned-to-me").header(HttpHeaders.AUTHORIZATION, "Bearer BRUNO"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[?(@.id == '%s')].outOfSla", ticketId).value(true));
  }

  // Closed after its deadline before the job marked it: out of SLA at the close (RIA-95).
  @Requirement("RIA-95")
  @Test
  void shouldMarkATicketClosedAfterItsDeadline() throws Exception {
    var ticketId = openTicket(SLA.plusHours(6), BRUNO);

    mvc.perform(
            post("/api/v1/tickets/{id}/close", ticketId)
                .header(HttpHeaders.AUTHORIZATION, "Bearer BRUNO"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("CLOSED"))
        .andExpect(jsonPath("$.outOfSla").value(true))
        .andExpect(jsonPath("$.outOfSlaAt").value(NOW.toString()));
  }
}
