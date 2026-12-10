package com.riaride.maintenance.internal.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.riaride.FixedClockConfiguration;
import com.riaride.TestcontainersConfiguration;
import com.riaride.accounts.TechnicianDirectory;
import com.riaride.accounts.TechnicianDirectoryUnavailableException;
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

// Integration test (Failsafe): PUT /api/v1/tickets/{id}/technician and
// GET /api/v1/tickets/assigned-to-me (RIA-93) through the real security filter chain, with
// PostgreSQL in Testcontainers and a fixed clock. Only the JwtDecoder and the accounts module's
// TechnicianDirectory (the module boundary to Keycloak, tested on its own in
// KeycloakTechnicianDirectoryIT) are replaced, so each test decides who is a technician and can
// prove Keycloak was not asked. Checks run in the order 401/403, 400, 404, 422/503; every error is
// a problem detail that leaves the ticket as it was and never repeats the submitted values.
@SpringBootTest
@AutoConfigureMockMvc
@Import({TestcontainersConfiguration.class, FixedClockConfiguration.class})
class TicketAssignmentApiIT {

  private static final String PROBLEM_JSON = "application/problem+json";
  private static final Instant NOW = FixedClockConfiguration.NOW;
  private static final Instant OPENED_AT = Instant.parse("2026-11-30T08:00:00Z");
  private static final Instant EARLIER = Instant.parse("2026-11-30T08:30:00Z");
  private static final UUID HUB = UUID.fromString("00000000-0000-0000-0000-00000000a093");

  // Keycloak user ids (token subjects) of the RodaLeve technicians Bruno Costa and Carla Dias,
  // and of the operator Sofia Ramos.
  private static final String BRUNO = "3f2b8c1e-5d4a-4e6f-9a7b-1c2d3e4f5a6b";
  private static final String CARLA = "8a9b0c1d-2e3f-4a5b-8c6d-7e8f9a0b1c2d";
  private static final String SOFIA = "5e6f7a8b-9c0d-4e1f-a2b3-c4d5e6f7a8b9";

  @Autowired private MockMvc mvc;

  @Autowired private JdbcTemplate jdbc;

  @MockitoBean private JwtDecoder jwtDecoder;

  @MockitoBean private TechnicianDirectory technicians;

  private UUID bike;

  @BeforeEach
  void seedHubAndBike() {
    removeTicketsVehiclesAndHub();
    jdbc.update(
        """
        insert into hub (id, name, kind, hotel_id, latitude, longitude, capacity)
        values (?, 'Salinas – RIA-93 test hub', 'TOURIST_SPOT', null, 40.63, -8.66, 10)
        """,
        HUB);
    bike = UUID.randomUUID();
    jdbc.update(
        """
        insert into vehicle (id, code, type, status, hub_id, battery_pct)
        values (?, 'RIA93-501', 'E_BIKE', 'MAINTENANCE', ?, 80)
        """,
        bike,
        HUB);
    for (var role : List.of("GUEST", "OPERATOR", "ADMIN", "HOTEL_MANAGER", "TECHNICIAN")) {
      when(jwtDecoder.decode(role)).thenReturn(jwt(role, UUID.randomUUID().toString()));
    }
    when(jwtDecoder.decode("BRUNO")).thenReturn(jwt("TECHNICIAN", BRUNO));
    when(jwtDecoder.decode("CARLA")).thenReturn(jwt("TECHNICIAN", CARLA));
  }

  // The tables are shared with other tests, so nothing is left behind; tickets go before bikes.
  @AfterEach
  void removeTicketsVehiclesAndHub() {
    jdbc.update(
        """
        delete from maintenance_ticket
        where vehicle_id in (select id from vehicle where code like 'RIA93-%')
        """);
    jdbc.update("delete from vehicle where code like 'RIA93-%'");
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

  // An open ticket for the test bike, due at slaDueAt, assigned at assignedAt to the technician,
  // or to nobody when technicianId is null.
  private UUID ticket(UUID id, Instant slaDueAt, String technicianId, Instant assignedAt) {
    jdbc.update(
        """
        insert into maintenance_ticket
            (id, vehicle_id, source, status, description, opened_at, sla_due_at, technician_id,
             assigned_at)
        values (?, ?, 'OPERATOR', 'OPEN', 'Rear brake does not work', ?, ?, ?, ?)
        """,
        id,
        bike,
        Timestamp.from(OPENED_AT),
        Timestamp.from(slaDueAt),
        technicianId,
        assignedAt == null ? null : Timestamp.from(assignedAt));
    return id;
  }

  private UUID unassignedTicket() {
    return ticket(UUID.randomUUID(), OPENED_AT.plus(Duration.ofHours(24)), null, null);
  }

  private Map<String, Object> stored(UUID ticketId) {
    return jdbc.queryForMap(
        """
        select status, description, opened_at, sla_due_at, technician_id, assigned_at
        from maintenance_ticket where id = ?
        """,
        ticketId);
  }

  private ResultActions assign(String token, Object ticketId, String json) throws Exception {
    var request =
        put("/api/v1/tickets/{id}/technician", ticketId)
            .contentType(MediaType.APPLICATION_JSON)
            .content(json);
    if (token != null) {
      request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
    }
    return mvc.perform(request);
  }

  private ResultActions assignedToMe(String token) throws Exception {
    var request = get("/api/v1/tickets/assigned-to-me");
    if (token != null) {
      request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
    }
    return mvc.perform(request);
  }

  private static String technician(String id) {
    return "{\"technicianId\": \"" + id + "\"}";
  }

  // The answer has the shape of RIA-92's POST /api/v1/tickets (the ticket and the state of its
  // bike), plus technicianId and assignedAt (Product Owner, checkpoint 1). The test tickets are
  // for bike RIA93-501, in maintenance, opened at 08:00 and due 24 hours later.
  private static ResultActions expectTheAssignedTicket(
      ResultActions response, UUID ticketId, String technicianId, String assignedAt)
      throws Exception {
    return response
        .andExpect(status().isOk())
        .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
        .andExpect(jsonPath("$.id").value(ticketId.toString()))
        .andExpect(jsonPath("$.vehicleCode").value("RIA93-501"))
        .andExpect(jsonPath("$.status").value("OPEN"))
        .andExpect(jsonPath("$.description").value("Rear brake does not work"))
        .andExpect(jsonPath("$.openedAt").value("2026-11-30T08:00:00Z"))
        .andExpect(jsonPath("$.slaDueAt").value("2026-12-01T08:00:00Z"))
        .andExpect(jsonPath("$.vehicleStatus").value("MAINTENANCE"))
        .andExpect(jsonPath("$.maintenancePending").value(false))
        .andExpect(jsonPath("$.technicianId").value(technicianId))
        .andExpect(jsonPath("$.assignedAt").value(assignedAt));
  }

  // --- Assigning ------------------------------------------------------------------------------

  @Requirement("RIA-93")
  @ParameterizedTest
  @ValueSource(strings = {"OPERATOR", "ADMIN"})
  void shouldAssignAnOpenTicketToATechnicianAndKeepItOpen(String role) throws Exception {
    var ticketId = unassignedTicket();
    when(technicians.isTechnician(BRUNO)).thenReturn(true);

    expectTheAssignedTicket(
        assign(role, ticketId, technician(BRUNO)), ticketId, BRUNO, "2026-11-30T10:00:00Z");

    assertThat(stored(ticketId))
        .containsEntry("status", "OPEN")
        .containsEntry("technician_id", BRUNO)
        .containsEntry("assigned_at", Timestamp.from(NOW));
  }

  @Requirement("RIA-93")
  @Test
  void shouldReplaceThePreviousTechnicianWithTheTimeOfTheNewAssignment() throws Exception {
    var ticketId = ticket(UUID.randomUUID(), OPENED_AT.plus(Duration.ofHours(24)), BRUNO, EARLIER);
    when(technicians.isTechnician(CARLA)).thenReturn(true);

    expectTheAssignedTicket(
        assign("OPERATOR", ticketId, technician(CARLA)), ticketId, CARLA, "2026-11-30T10:00:00Z");

    assertThat(stored(ticketId))
        .containsEntry("technician_id", CARLA)
        .containsEntry("assigned_at", Timestamp.from(NOW));
  }

  // Product Owner, 29 November 2026: the time to repair is not reset.
  @Requirement("RIA-93")
  @Test
  void shouldKeepTheTimeOfTheAssignmentWhenTheSameTechnicianIsAssignedAgain() throws Exception {
    var ticketId = ticket(UUID.randomUUID(), OPENED_AT.plus(Duration.ofHours(24)), BRUNO, EARLIER);
    var before = stored(ticketId);
    when(technicians.isTechnician(BRUNO)).thenReturn(true);

    expectTheAssignedTicket(
        assign("OPERATOR", ticketId, technician(BRUNO)), ticketId, BRUNO, "2026-11-30T08:30:00Z");

    assertThat(stored(ticketId)).isEqualTo(before);
  }

  // vehicleStatus and maintenancePending give the bike's state at the time of the assignment: a
  // bike still out on its trip is in use and flagged until the trip ends (RIA-92).
  @Requirement("RIA-93")
  @Test
  void shouldGiveTheCurrentStateOfABikeStillInUse() throws Exception {
    var inUse = UUID.randomUUID();
    jdbc.update(
        """
        insert into vehicle (id, code, type, status, hub_id, battery_pct, maintenance_pending)
        values (?, 'RIA93-502', 'E_BIKE', 'IN_USE', null, 80, true)
        """,
        inUse);
    var ticketId = UUID.randomUUID();
    jdbc.update(
        """
        insert into maintenance_ticket
            (id, vehicle_id, source, status, description, opened_at, sla_due_at)
        values (?, ?, 'OPERATOR', 'OPEN', 'Guest reported a strange noise', ?, ?)
        """,
        ticketId,
        inUse,
        Timestamp.from(OPENED_AT),
        Timestamp.from(OPENED_AT.plus(Duration.ofHours(24))));
    when(technicians.isTechnician(BRUNO)).thenReturn(true);

    assign("OPERATOR", ticketId, technician(BRUNO))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.vehicleCode").value("RIA93-502"))
        .andExpect(jsonPath("$.description").value("Guest reported a strange noise"))
        .andExpect(jsonPath("$.vehicleStatus").value("IN_USE"))
        .andExpect(jsonPath("$.maintenancePending").value(true))
        .andExpect(jsonPath("$.technicianId").value(BRUNO));
  }

  // --- 400: the request -----------------------------------------------------------------------

  // Missing, null, empty, a name instead of an id, and the limits of the UUID format: uppercase,
  // 35 and 37 characters. None reaches Keycloak.
  @Requirement("RIA-93")
  @ParameterizedTest
  @ValueSource(
      strings = {
        "{}",
        "{\"technicianId\": null}",
        "{\"technicianId\": \"\"}",
        "{\"technicianId\": \"bruno.costa\"}",
        "{\"technicianId\": \"3F2B8C1E-5D4A-4E6F-9A7B-1C2D3E4F5A6B\"}",
        "{\"technicianId\": \"3f2b8c1e-5d4a-4e6f-9a7b-1c2d3e4f5a6\"}",
        "{\"technicianId\": \"3f2b8c1e-5d4a-4e6f-9a7b-1c2d3e4f5a6b0\"}"
      })
  void shouldRefuseAMissingOrMalformedTechnicianIdWithoutCallingKeycloak(String json)
      throws Exception {
    var ticketId = unassignedTicket();
    var before = stored(ticketId);

    assign("OPERATOR", ticketId, json)
        .andExpect(status().isBadRequest())
        .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON))
        .andExpect(jsonPath("$.status").value(400))
        .andExpect(jsonPath("$.title").isNotEmpty())
        .andExpect(jsonPath("$['invalid-params'][0].name").value("technicianId"));

    verifyNoInteractions(technicians);
    assertThat(stored(ticketId)).isEqualTo(before);
  }

  @Requirement("RIA-93")
  @ParameterizedTest
  @ValueSource(strings = {"not json", "{\"technicianId\": ", "[]"})
  void shouldRefuseABodyThatIsNotAnAssignment(String body) throws Exception {
    var ticketId = unassignedTicket();
    var before = stored(ticketId);

    assign("OPERATOR", ticketId, body)
        .andExpect(status().isBadRequest())
        .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON))
        .andExpect(jsonPath("$.status").value(400));

    verifyNoInteractions(technicians);
    assertThat(stored(ticketId)).isEqualTo(before);
  }

  // Product Owner, checkpoint 1: as for bikes (ChangeVehicleStatusApiIT), a ticket id that is
  // not a UUID is a 400 for the roles that may assign; the others still get 403.
  @Requirement("RIA-93")
  @ParameterizedTest
  @ValueSource(strings = {"OPERATOR", "ADMIN"})
  void shouldRejectATicketIdThatIsNotAUuid(String role) throws Exception {
    assign(role, "not-a-uuid", technician(BRUNO))
        .andExpect(status().isBadRequest())
        .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON))
        .andExpect(jsonPath("$.status").value(400))
        .andExpect(jsonPath("$.title").isNotEmpty());

    verifyNoInteractions(technicians);
  }

  // 400 comes before 404: a malformed id is reported even for a ticket that does not exist.
  @Requirement("RIA-93")
  @Test
  void shouldReportAMalformedTechnicianIdBeforeAnUnknownTicket() throws Exception {
    assign("OPERATOR", UUID.randomUUID(), technician("bruno.costa"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$['invalid-params'][0].name").value("technicianId"));

    verifyNoInteractions(technicians);
  }

  // --- 404: the ticket ------------------------------------------------------------------------

  @Requirement("RIA-93")
  @Test
  void shouldAnswer404ForAnUnknownTicketWithoutCallingKeycloak() throws Exception {
    assign("OPERATOR", UUID.randomUUID(), technician(SOFIA))
        .andExpect(status().isNotFound())
        .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON))
        .andExpect(jsonPath("$.status").value(404))
        .andExpect(jsonPath("$.title").isNotEmpty());

    verifyNoInteractions(technicians);
  }

  // --- 422 and 503: the technician ------------------------------------------------------------

  // Not a technician, no such user and a disabled user are all the same answer (accounts).
  @Requirement("RIA-93")
  @Test
  void shouldRefuseAUserWhoIsNotATechnicianWith422AndLeaveTheTicketUnassigned() throws Exception {
    var ticketId = unassignedTicket();
    var before = stored(ticketId);
    when(technicians.isTechnician(SOFIA)).thenReturn(false);

    assign("OPERATOR", ticketId, technician(SOFIA))
        .andExpect(status().isUnprocessableContent())
        .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON))
        .andExpect(jsonPath("$.status").value(422))
        .andExpect(jsonPath("$.title").isNotEmpty())
        .andExpect(jsonPath("$['invalid-params'][0].name").value("technicianId"));

    verify(technicians).isTechnician(SOFIA);
    assertThat(stored(ticketId)).isEqualTo(before);
  }

  // A 422 leaves a ticket that has a technician with that technician.
  @Requirement("RIA-93")
  @Test
  void shouldKeepTheCurrentTechnicianWhenTheNewOneIsRefused() throws Exception {
    var ticketId = ticket(UUID.randomUUID(), OPENED_AT.plus(Duration.ofHours(24)), BRUNO, EARLIER);
    var before = stored(ticketId);
    when(technicians.isTechnician(SOFIA)).thenReturn(false);

    assign("OPERATOR", ticketId, technician(SOFIA)).andExpect(status().isUnprocessableContent());

    assertThat(stored(ticketId)).isEqualTo(before);
  }

  @Requirement("RIA-93")
  @Test
  void shouldAnswer503WhenTheIdentityProviderIsUnavailableAndLeaveTheTicketUnassigned()
      throws Exception {
    var ticketId = unassignedTicket();
    var before = stored(ticketId);
    when(technicians.isTechnician(anyString()))
        .thenThrow(new TechnicianDirectoryUnavailableException("Keycloak answered HTTP 500", null));

    assign("OPERATOR", ticketId, technician(BRUNO))
        .andExpect(status().isServiceUnavailable())
        .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON))
        .andExpect(jsonPath("$.status").value(503))
        .andExpect(jsonPath("$.title").isNotEmpty())
        .andExpect(jsonPath("$.detail", Matchers.not(Matchers.containsString("HTTP 500"))));

    assertThat(stored(ticketId)).isEqualTo(before);
  }

  // Problem details never repeat what was submitted (QA Manual 3.4).
  @Requirement("RIA-93")
  @Test
  void shouldNotRepeatTheSubmittedValuesInAProblemDetail() throws Exception {
    var ticketId = unassignedTicket();
    when(technicians.isTechnician(SOFIA)).thenReturn(false);

    var malformed =
        assign("OPERATOR", ticketId, technician("MARKER-TECHNICIAN"))
            .andExpect(status().isBadRequest())
            .andReturn()
            .getResponse()
            .getContentAsString();
    var notATechnician =
        assign("OPERATOR", ticketId, technician(SOFIA))
            .andExpect(status().isUnprocessableContent())
            .andReturn()
            .getResponse()
            .getContentAsString();

    assertThat(malformed).doesNotContain("MARKER");
    assertThat(notATechnician).doesNotContain(SOFIA);
  }

  // --- 401 and 403: the role ------------------------------------------------------------------

  @Requirement("RIA-93")
  @ParameterizedTest
  @ValueSource(strings = {"GUEST", "HOTEL_MANAGER", "TECHNICIAN"})
  void shouldRefuseOtherRolesWith403BeforeReadingTheBody(String role) throws Exception {
    var ticketId = unassignedTicket();
    final var before = stored(ticketId);

    assign(role, ticketId, "not json").andExpect(status().isForbidden());
    assign(role, ticketId, technician(BRUNO))
        .andExpect(status().isForbidden())
        .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON));
    assign(role, "not-a-uuid", technician(BRUNO)).andExpect(status().isForbidden());

    verifyNoInteractions(technicians);
    assertThat(stored(ticketId)).isEqualTo(before);
  }

  @Requirement("RIA-93")
  @Test
  void shouldRefuseAnAssignmentWithoutATokenWith401() throws Exception {
    var ticketId = unassignedTicket();

    assign(null, ticketId, technician(BRUNO))
        .andExpect(status().isUnauthorized())
        .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON));

    verifyNoInteractions(technicians);
    assertThat(stored(ticketId).get("technician_id")).isNull();
  }

  // --- The technician's list ------------------------------------------------------------------

  // Earliest deadline first, then by id for equal deadlines; only the caller's own tickets.
  @Requirement("RIA-93")
  @Test
  void shouldListOnlyTheTechniciansOwnTicketsByDeadlineThenById() throws Exception {
    var dueAtTen = Instant.parse("2026-12-01T10:00:00Z");
    var dueAtNoon = Instant.parse("2026-12-01T12:00:00Z");
    var noon =
        ticket(UUID.fromString("00000000-0000-0000-0000-0000000093a3"), dueAtNoon, BRUNO, NOW);
    var tenB =
        ticket(UUID.fromString("00000000-0000-0000-0000-0000000093a2"), dueAtTen, BRUNO, NOW);
    var tenA =
        ticket(UUID.fromString("00000000-0000-0000-0000-0000000093a1"), dueAtTen, BRUNO, NOW);
    ticket(UUID.randomUUID(), Instant.parse("2026-12-01T09:00:00Z"), CARLA, NOW);
    ticket(UUID.randomUUID(), Instant.parse("2026-12-01T08:00:00Z"), null, null);

    assignedToMe("BRUNO")
        .andExpect(status().isOk())
        .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
        .andExpect(jsonPath("$.length()").value(3))
        .andExpect(jsonPath("$[0].id").value(tenA.toString()))
        .andExpect(jsonPath("$[1].id").value(tenB.toString()))
        .andExpect(jsonPath("$[2].id").value(noon.toString()));
  }

  @Requirement("RIA-93")
  @Test
  void shouldDescribeEachListedTicket() throws Exception {
    var ticketId = ticket(UUID.randomUUID(), Instant.parse("2026-12-01T08:00:00Z"), BRUNO, EARLIER);

    assignedToMe("BRUNO")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].id").value(ticketId.toString()))
        .andExpect(jsonPath("$[0].vehicleCode").value("RIA93-501"))
        .andExpect(jsonPath("$[0].status").value("OPEN"))
        .andExpect(jsonPath("$[0].description").value("Rear brake does not work"))
        .andExpect(jsonPath("$[0].openedAt").value("2026-11-30T08:00:00Z"))
        .andExpect(jsonPath("$[0].slaDueAt").value("2026-12-01T08:00:00Z"));
  }

  @Requirement("RIA-93")
  @Test
  void shouldGiveAnEmptyListToATechnicianWithNoTickets() throws Exception {
    ticket(UUID.randomUUID(), Instant.parse("2026-12-01T09:00:00Z"), BRUNO, NOW);
    unassignedTicket();

    assignedToMe("CARLA").andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
  }

  // The previous technician's list loses the ticket; the new one's gains it.
  @Requirement("RIA-93")
  @Test
  void shouldMoveAReassignedTicketToTheNewTechniciansList() throws Exception {
    var ticketId = ticket(UUID.randomUUID(), OPENED_AT.plus(Duration.ofHours(24)), BRUNO, EARLIER);
    when(technicians.isTechnician(CARLA)).thenReturn(true);

    assign("OPERATOR", ticketId, technician(CARLA)).andExpect(status().isOk());

    assignedToMe("BRUNO").andExpect(jsonPath("$.length()").value(0));
    assignedToMe("CARLA").andExpect(jsonPath("$[0].id").value(ticketId.toString()));
  }

  @Requirement("RIA-93")
  @ParameterizedTest
  @ValueSource(strings = {"GUEST", "OPERATOR", "ADMIN", "HOTEL_MANAGER"})
  void shouldRefuseTheListToOtherRolesWith403(String role) throws Exception {
    assignedToMe(role)
        .andExpect(status().isForbidden())
        .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON));
  }

  @Requirement("RIA-93")
  @Test
  void shouldRefuseTheListWithoutATokenWith401() throws Exception {
    assignedToMe(null).andExpect(status().isUnauthorized());
  }

  // --- Every open ticket (RIA-1090) ---------------------------------------------------------

  private ResultActions openTickets(String token) throws Exception {
    var request = get("/api/v1/tickets");
    if (token != null) {
      request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
    }
    return mvc.perform(request);
  }

  private void closedTicket() {
    jdbc.update(
        """
        insert into maintenance_ticket
            (id, vehicle_id, source, status, description, opened_at, sla_due_at, technician_id,
             assigned_at, resolved_at)
        values (?, ?, 'OPERATOR', 'CLOSED', 'Fixed already', ?, ?, ?, ?, ?)
        """,
        UUID.randomUUID(),
        bike,
        Timestamp.from(OPENED_AT),
        Timestamp.from(Instant.parse("2026-12-01T07:00:00Z")),
        BRUNO,
        Timestamp.from(EARLIER),
        Timestamp.from(NOW));
  }

  // An operator sees every open ticket, assigned or not and opened by anyone, earliest deadline
  // first, so one not assigned right away can still be assigned (RIA-93) and the fleet dashboard
  // lists it by SLA deadline (RIA-120).
  @Requirement("RIA-93")
  @ParameterizedTest
  @ValueSource(strings = {"OPERATOR", "ADMIN"})
  void shouldListEveryOpenTicketByDeadlineThenById(String role) throws Exception {
    var dueAtTen = Instant.parse("2026-12-01T10:00:00Z");
    var noon =
        ticket(
            UUID.fromString("00000000-0000-0000-0000-0000000090a3"),
            Instant.parse("2026-12-01T12:00:00Z"),
            BRUNO,
            NOW);
    var tenB =
        ticket(UUID.fromString("00000000-0000-0000-0000-0000000090a2"), dueAtTen, null, null);
    var tenA =
        ticket(UUID.fromString("00000000-0000-0000-0000-0000000090a1"), dueAtTen, CARLA, NOW);
    closedTicket();

    openTickets(role)
        .andExpect(status().isOk())
        .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
        .andExpect(jsonPath("$.length()").value(3))
        .andExpect(jsonPath("$[0].id").value(tenA.toString()))
        .andExpect(jsonPath("$[0].technicianId").value(CARLA))
        .andExpect(jsonPath("$[1].id").value(tenB.toString()))
        .andExpect(jsonPath("$[1].technicianId").value(nullValue()))
        .andExpect(jsonPath("$[2].id").value(noon.toString()));
  }

  @Requirement("RIA-93")
  @Test
  void shouldDescribeEachOpenTicketWithTheStateOfItsBike() throws Exception {
    var ticketId = unassignedTicket();

    openTickets("OPERATOR")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].id").value(ticketId.toString()))
        .andExpect(jsonPath("$[0].vehicleCode").value("RIA93-501"))
        .andExpect(jsonPath("$[0].status").value("OPEN"))
        .andExpect(jsonPath("$[0].description").value("Rear brake does not work"))
        .andExpect(jsonPath("$[0].slaDueAt").value("2026-12-01T08:00:00Z"))
        .andExpect(jsonPath("$[0].vehicleStatus").value("MAINTENANCE"))
        .andExpect(jsonPath("$[0].maintenancePending").value(false));
  }

  @Requirement("RIA-93")
  @Test
  void shouldGiveAnEmptyListWhenNoTicketIsOpen() throws Exception {
    closedTicket();

    openTickets("OPERATOR").andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
  }

  @Requirement("RIA-93")
  @ParameterizedTest
  @ValueSource(strings = {"GUEST", "TECHNICIAN", "HOTEL_MANAGER"})
  void shouldRefuseEveryOpenTicketToOtherRolesWith403(String role) throws Exception {
    openTickets(role)
        .andExpect(status().isForbidden())
        .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON));
  }

  @Requirement("RIA-93")
  @Test
  void shouldRefuseEveryOpenTicketWithoutATokenWith401() throws Exception {
    openTickets(null).andExpect(status().isUnauthorized());
  }
}
