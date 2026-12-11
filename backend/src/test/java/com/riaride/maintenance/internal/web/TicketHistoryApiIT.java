package com.riaride.maintenance.internal.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.jayway.jsonpath.JsonPath;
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

// Integration test (Failsafe): the bike's hub on a ticket, the resolution note of a close and the
// lists of closed tickets (RIA-1145), through the real security filter chain, with PostgreSQL in
// Testcontainers and the fixed clock. Only the JwtDecoder is replaced. The database is shared with
// other tests, so the assertions only look at this test's bikes.
@IntegrationTest
class TicketHistoryApiIT {

  private static final String PROBLEM_JSON = "application/problem+json";
  private static final Instant OPENED_AT = Instant.parse("2026-11-30T08:00:00Z");
  private static final UUID HUB = UUID.fromString("00000000-0000-0000-0000-00000000a145");

  // Keycloak user ids (token subjects) of the RodaLeve technicians Bruno Costa and Carla Dias.
  private static final String BRUNO = "3f2b8c1e-5d4a-4e6f-9a7b-1c2d3e4f5a6b";
  private static final String CARLA = "8a9b0c1d-2e3f-4a5b-8c6d-7e8f9a0b1c2d";

  @Autowired private MockMvc mvc;

  @Autowired private JdbcTemplate jdbc;

  @Autowired private JwtDecoder jwtDecoder;

  private UUID dockedBike;
  private UUID riddenBike;

  @BeforeEach
  void seedHubAndBikes() {
    removeTicketsVehiclesAndHub();
    jdbc.update(
        """
        insert into hub (id, name, kind, hotel_id, latitude, longitude, capacity)
        values (?, 'Salinas – RIA-1145 test hub', 'TOURIST_SPOT', null, 40.63, -8.66, 10)
        """,
        HUB);
    dockedBike = bike("RIA1145-1", "MAINTENANCE", HUB);
    riddenBike = bike("RIA1145-2", "IN_USE", null);
    givenToken("OPERATOR", "OPERATOR", UUID.randomUUID().toString());
    givenToken("ADMIN", "ADMIN", UUID.randomUUID().toString());
    givenToken("BRUNO", "TECHNICIAN", BRUNO);
    givenToken("CARLA", "TECHNICIAN", CARLA);
  }

  @AfterEach
  void removeTicketsVehiclesAndHub() {
    jdbc.update(
        """
        delete from maintenance_ticket
        where vehicle_id in (select id from vehicle where code like 'RIA1145-%')
        """);
    jdbc.update("delete from vehicle where code like 'RIA1145-%'");
    jdbc.update("delete from hub where id = ?", HUB);
  }

  private UUID bike(String code, String status, UUID hubId) {
    var id = UUID.randomUUID();
    jdbc.update(
        """
        insert into vehicle (id, code, type, status, hub_id, battery_pct)
        values (?, ?, 'E_BIKE', ?, ?, 80)
        """,
        id,
        code,
        status,
        hubId);
    return id;
  }

  private void givenToken(String token, String role, String subject) {
    when(jwtDecoder.decode(token))
        .thenReturn(
            Jwt.withTokenValue(token)
                .header("alg", "RS256")
                .subject(subject)
                .issuedAt(Instant.now())
                .expiresAt(Instant.now().plusSeconds(300))
                .claim("realm_access", Map.of("roles", List.of(role)))
                .build());
  }

  private UUID openTicket(UUID bike, String technicianId) {
    var id = UUID.randomUUID();
    jdbc.update(
        """
        insert into maintenance_ticket
            (id, vehicle_id, source, status, description, opened_at, sla_due_at, technician_id,
             assigned_at)
        values (?, ?, 'OPERATOR', 'OPEN', 'Chain keeps slipping', ?, ?, ?, ?)
        """,
        id,
        bike,
        Timestamp.from(OPENED_AT),
        Timestamp.from(OPENED_AT.plus(Duration.ofHours(24))),
        technicianId,
        Timestamp.from(OPENED_AT));
    return id;
  }

  private UUID closedTicket(UUID bike, String technicianId, String resolvedAt, String note) {
    var id = openTicket(bike, technicianId);
    jdbc.update(
        """
        update maintenance_ticket set status = 'CLOSED', resolved_at = ?, resolution_note = ?
        where id = ?
        """,
        Timestamp.from(Instant.parse(resolvedAt)),
        note,
        id);
    return id;
  }

  private ResultActions list(String token, String path) throws Exception {
    return mvc.perform(get(path).header(HttpHeaders.AUTHORIZATION, "Bearer " + token));
  }

  private ResultActions close(UUID ticketId, String body) throws Exception {
    return mvc.perform(
        post("/api/v1/tickets/{id}/close", ticketId)
            .header(HttpHeaders.AUTHORIZATION, "Bearer BRUNO")
            .contentType(MediaType.APPLICATION_JSON)
            .content(body));
  }

  private String storedNote(UUID ticketId) {
    return jdbc.queryForObject(
        "select resolution_note from maintenance_ticket where id = ?", String.class, ticketId);
  }

  private String storedStatus(UUID ticketId) {
    return jdbc.queryForObject(
        "select status from maintenance_ticket where id = ?", String.class, ticketId);
  }

  // The ids of the test's tickets in the answer, in the order listed.
  private List<String> listedIds(ResultActions response, UUID... ours) throws Exception {
    List<String> ids =
        JsonPath.read(response.andReturn().getResponse().getContentAsString(), "$[*].id");
    var expected = List.of(ours).stream().map(UUID::toString).toList();
    return ids.stream().filter(expected::contains).toList();
  }

  @Requirement("RIA-1145")
  @Test
  void shouldNameTheHubOfTheBikeOnAnOpenTicketAndNoneForABikeOnATrip() throws Exception {
    var docked = openTicket(dockedBike, BRUNO);
    var ridden = openTicket(riddenBike, BRUNO);

    list("BRUNO", "/api/v1/tickets/assigned-to-me")
        .andExpect(status().isOk())
        .andExpect(
            jsonPath("$[?(@.id == '" + docked + "')].hubName").value("Salinas – RIA-1145 test hub"))
        .andExpect(jsonPath("$[?(@.id == '" + ridden + "' && @.hubName == null)]").isNotEmpty());
  }

  @Requirement("RIA-1145")
  @Test
  void shouldStoreTheResolutionNoteOfAClose() throws Exception {
    var ticket = openTicket(dockedBike, BRUNO);

    close(ticket, "{\"resolutionNote\": \"  Replaced the chain. \"}")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.resolutionNote").value("Replaced the chain."));

    assertThat(storedNote(ticket)).isEqualTo("Replaced the chain.");
  }

  @Requirement("RIA-1145")
  @ParameterizedTest
  @ValueSource(strings = {"{}", "{\"resolutionNote\": null}", "{\"resolutionNote\": \"   \"}", ""})
  void shouldCloseWithoutANote(String body) throws Exception {
    var ticket = openTicket(dockedBike, BRUNO);

    close(ticket, body).andExpect(status().isOk());

    assertThat(storedStatus(ticket)).isEqualTo("CLOSED");
    assertThat(storedNote(ticket)).isNull();
  }

  @Requirement("RIA-1145")
  @Test
  void shouldRefuseATooLongNoteWith400NamingTheField() throws Exception {
    var ticket = openTicket(dockedBike, BRUNO);

    close(ticket, "{\"resolutionNote\": \"" + "x".repeat(501) + "\"}")
        .andExpect(status().isBadRequest())
        .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON))
        .andExpect(jsonPath("$.invalid-params[0].name").value("resolutionNote"));

    assertThat(storedStatus(ticket)).isEqualTo("OPEN");
  }

  @Requirement("RIA-1145")
  @Test
  void shouldRefuseABodyThatIsNotJsonWith400() throws Exception {
    var ticket = openTicket(dockedBike, BRUNO);

    close(ticket, "{not json")
        .andExpect(status().isBadRequest())
        .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON));

    assertThat(storedStatus(ticket)).isEqualTo("OPEN");
  }

  @Requirement("RIA-1145")
  @Test
  void shouldListOnlyTheTechniciansOwnClosedTicketsTheLastClosedFirst() throws Exception {
    var earlier = closedTicket(dockedBike, BRUNO, "2026-11-30T09:00:00Z", "Replaced the chain.");
    var later = closedTicket(riddenBike, BRUNO, "2026-11-30T09:30:00Z", null);
    var carlas = closedTicket(dockedBike, CARLA, "2026-11-30T09:45:00Z", "New brake pads.");
    var open = openTicket(dockedBike, BRUNO);

    var response = list("BRUNO", "/api/v1/tickets/assigned-to-me/closed");

    response
        .andExpect(status().isOk())
        .andExpect(
            jsonPath("$[?(@.id == '" + earlier + "')].resolutionNote").value("Replaced the chain."))
        .andExpect(
            jsonPath("$[?(@.id == '" + earlier + "')].resolvedAt").value("2026-11-30T09:00:00Z"));
    assertThat(listedIds(response, earlier, later, carlas, open))
        .containsExactly(later.toString(), earlier.toString());
  }

  @Requirement("RIA-1145")
  @ParameterizedTest
  @ValueSource(strings = {"OPERATOR", "ADMIN"})
  void shouldListEveryClosedTicketForOperatorsAndAdmins(String role) throws Exception {
    var brunos = closedTicket(dockedBike, BRUNO, "2026-11-30T09:00:00Z", null);
    var carlas = closedTicket(riddenBike, CARLA, "2026-11-30T09:45:00Z", "New brake pads.");
    var open = openTicket(dockedBike, BRUNO);

    var response = list(role, "/api/v1/tickets/closed");

    response.andExpect(status().isOk());
    assertThat(listedIds(response, brunos, carlas, open))
        .containsExactly(carlas.toString(), brunos.toString());
  }
}
