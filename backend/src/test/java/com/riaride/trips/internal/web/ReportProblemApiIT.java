package com.riaride.trips.internal.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.riaride.IntegrationTest;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

// Integration test (Failsafe): POST /api/v1/trips/{id}/problem through the real security filter
// chain, with PostgreSQL in Testcontainers (RIA-133). A guest reports a problem with the bike of
// their own trip, in use or just ended, once per trip; the ticket has the source GUEST and the bike
// is flagged until its trip ends, or taken out of service once it is back. Only the JwtDecoder is
// replaced, so the tests choose the caller.
@IntegrationTest
class ReportProblemApiIT {

  private static final String PROBLEM_JSON = "application/problem+json";
  private static final String MARES_CENTRO = "00000000-0000-0000-0000-000000000001";
  private static final String MARES_PRAIA = "00000000-0000-0000-0000-000000000002";
  private static final String MARES_SALINAS = "00000000-0000-0000-0000-000000000003";
  private static final String RITA = "rita-token";
  private static final String TOMAS = "tomas-token";
  private static final String OPERATOR = "operator-token";
  private static final String RITA_SUBJECT = "6a1e7f3b-4c2d-4e8f-9a0b-1c2d3e4f5a60";
  private static final String TOMAS_SUBJECT = "7b2f8a4c-5d3e-4f9a-8b1c-2d3e4f5a6b71";

  @Autowired private MockMvc mvc;

  @Autowired private JdbcTemplate jdbc;

  @Autowired private JwtDecoder jwtDecoder;

  private UUID centro;
  private UUID praia;
  private UUID salinas;
  private UUID ritasTrip;
  private UUID tomasTrip;

  // Marés Praia has room for 2 bikes and Marés Salinas for 8; each test docks the bikes it needs.
  @BeforeEach
  void hubsAndTripsInUse() {
    when(jwtDecoder.decode(RITA)).thenReturn(jwt(RITA, RITA_SUBJECT, "GUEST"));
    when(jwtDecoder.decode(TOMAS)).thenReturn(jwt(TOMAS, TOMAS_SUBJECT, "GUEST"));
    when(jwtDecoder.decode(OPERATOR))
        .thenReturn(jwt(OPERATOR, UUID.randomUUID().toString(), "OPERATOR"));
    centro = givenHub("Marés Centro", MARES_CENTRO, 40.6443, -8.6455, 12);
    praia = givenHub("Marés Praia", MARES_PRAIA, 40.6405, -8.7538, 2);
    salinas = givenHub("Marés Salinas", MARES_SALINAS, 40.6510, -8.6820, 8);
    ritasTrip = givenTripInUse(RITA_SUBJECT, "TRPA2345", "rita.almeida@example.test", "EB-301");
    tomasTrip = givenTripInUse(TOMAS_SUBJECT, "TRPB2345", "tomas.ferreira@example.test", "EB-302");
  }

  @AfterEach
  void cleanUp() {
    jdbc.update("delete from maintenance_ticket");
    jdbc.update("delete from trip");
    jdbc.update("delete from reservation");
    jdbc.update("delete from vehicle");
    jdbc.update("delete from hub");
    jdbc.update("delete from pass");
    jdbc.update("delete from guest");
    jdbc.update("delete from stay");
  }

  private static Jwt jwt(String token, String subject, String role) {
    return Jwt.withTokenValue(token)
        .header("alg", "RS256")
        .subject(subject)
        .issuedAt(Instant.now())
        .expiresAt(Instant.now().plusSeconds(300))
        .claim("realm_access", Map.of("roles", List.of(role)))
        .build();
  }

  private UUID givenHub(
      String name, String hotelId, double latitude, double longitude, int capacity) {
    var hubId = UUID.randomUUID();
    jdbc.update(
        """
        insert into hub (id, name, kind, hotel_id, latitude, longitude, capacity)
        values (?, ?, 'HOTEL', ?::uuid, ?, ?, ?)
        """,
        hubId,
        name,
        hotelId,
        latitude,
        longitude,
        capacity);
    return hubId;
  }

  private void givenDockedBikes(UUID hubId, int count) {
    for (var i = 0; i < count; i++) {
      jdbc.update(
          """
          insert into vehicle (id, code, type, status, hub_id, battery_pct)
          values (?, ?, 'E_BIKE', 'AVAILABLE', ?, 80)
          """,
          UUID.randomUUID(),
          "DK-" + UUID.randomUUID().toString().substring(0, 8),
          hubId);
    }
  }

  // A guest with an active stay and an active stay pass, riding a bike taken from Marés Centro 40
  // minutes ago: the bike is in use and off its hub, the reservation used and the trip in use.
  private UUID givenTripInUse(String keycloakId, String stayCode, String email, String code) {
    var stayId = UUID.randomUUID();
    jdbc.update(
        """
        insert into stay (id, hotel_id, guest_name, stay_code, check_in, check_out, status)
        values (?, ?::uuid, 'Rita Almeida', ?, date '2026-11-28', date '2026-12-02', 'ACTIVE')
        """,
        stayId,
        MARES_CENTRO,
        stayCode);
    var guestId = UUID.randomUUID();
    jdbc.update(
        "insert into guest (id, keycloak_id, stay_id, email, locale) values (?, ?, ?, ?, 'pt')",
        guestId,
        keycloakId,
        stayId,
        email);
    var passId = UUID.randomUUID();
    jdbc.update(
        """
        insert into pass (id, guest_id, pass_type, status, price_cents, deposit_cents,
                          deposit_status, activated_at, expires_at, stay_ends_at)
        values (?, ?, 'STAY', 'ACTIVE', 4000, 5000, 'HELD', timestamptz '2026-11-30T09:20:00Z',
                timestamptz '2026-12-03T00:00:00Z', timestamptz '2026-12-03T00:00:00Z')
        """,
        passId,
        guestId);
    var vehicleId = UUID.randomUUID();
    jdbc.update(
        """
        insert into vehicle (id, code, type, status, hub_id, battery_pct)
        values (?, ?, 'E_BIKE', 'IN_USE', null, 80)
        """,
        vehicleId,
        code);
    var reservationId = UUID.randomUUID();
    jdbc.update(
        """
        insert into reservation (id, pass_id, vehicle_id, vehicle_code, hub_id, status, created_at,
                                 expires_at)
        values (?, ?, ?, ?, ?, 'USED', timestamptz '2026-11-30T09:20:00Z',
                timestamptz '2026-11-30T09:35:00Z')
        """,
        reservationId,
        passId,
        vehicleId,
        code,
        centro);
    var tripId = UUID.randomUUID();
    jdbc.update(
        """
        insert into trip (id, guest_id, pass_id, reservation_id, vehicle_id, vehicle_code, hub_id,
                          status, requested_at, started_at)
        values (?, ?, ?, ?, ?, ?, ?, 'IN_USE', timestamptz '2026-11-30T09:20:00Z',
                timestamptz '2026-11-30T09:20:05Z')
        """,
        tripId,
        guestId,
        passId,
        reservationId,
        vehicleId,
        code,
        centro);
    return tripId;
  }

  private ResultActions report(String token, UUID tripId, String body) throws Exception {
    return mvc.perform(
        MockMvcRequestBuilders.post("/api/v1/trips/{id}/problem", tripId)
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
            .contentType(MediaType.APPLICATION_JSON)
            .content(body));
  }

  private ResultActions report(String token, UUID tripId) throws Exception {
    return report(token, tripId, "{\"description\": \"The brake squeals\"}");
  }

  @Requirement("RIA-3830")
  @Test
  void shouldOpenAGuestTicketForTheBikeOfATripInUse() throws Exception {
    report(RITA, ritasTrip)
        .andExpect(status().isCreated())
        .andExpect(jsonPath("$.ticketId").exists());

    var ticket =
        jdbc.queryForMap(
            "select t.source, t.status, t.description, v.code from maintenance_ticket t"
                + " join vehicle v on v.id = t.vehicle_id");
    assertThat(ticket)
        .containsEntry("source", "GUEST")
        .containsEntry("status", "OPEN")
        .containsEntry("description", "The brake squeals")
        .containsEntry("code", "EB-301");
    assertThat(
            jdbc.queryForObject(
                "select problem_ticket_id is not null from trip where id = ?",
                Boolean.class,
                ritasTrip))
        .isTrue();
    // The trip goes on; the bike is not taken from under the rider.
    assertThat(bike("EB-301")).containsEntry("status", "IN_USE");
    assertThat(jdbc.queryForObject("select count(*) from maintenance_ticket", Integer.class))
        .isEqualTo(1);
  }

  @Requirement("RIA-3830")
  @Test
  void shouldTakeTheBikeOutOfServiceWhenTheTripHasEnded() throws Exception {
    jdbc.update(
        "update trip set status = 'ENDED', ended_at = timestamptz '2026-11-30T09:50:00Z',"
            + " end_hub_id = ? where id = ?",
        centro,
        ritasTrip);
    jdbc.update(
        "update vehicle set status = 'AVAILABLE', hub_id = ? where code = 'EB-301'", centro);

    report(RITA, ritasTrip).andExpect(status().isCreated());

    assertThat(bike("EB-301")).containsEntry("status", "MAINTENANCE");
  }

  // Today is 10:00; a trip that ended at 09:20 is past the 30-minute window, and its bike may be
  // someone else's by now.
  @Requirement("RIA-3830")
  @Test
  void shouldRefuseATripThatEndedMoreThanThirtyMinutesAgo() throws Exception {
    jdbc.update(
        "update trip set status = 'ENDED', ended_at = timestamptz '2026-11-30T09:20:00Z',"
            + " end_hub_id = ? where id = ?",
        centro,
        ritasTrip);

    report(RITA, ritasTrip)
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.title").value("Problem not reportable"));

    assertThat(jdbc.queryForObject("select count(*) from maintenance_ticket", Integer.class))
        .isZero();
  }

  @Requirement("RIA-3830")
  @Test
  void shouldRefuseASecondReportForTheSameTrip() throws Exception {
    report(RITA, ritasTrip).andExpect(status().isCreated());

    report(RITA, ritasTrip)
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.title").value("Problem already reported"));

    assertThat(jdbc.queryForObject("select count(*) from maintenance_ticket", Integer.class))
        .isEqualTo(1);
  }

  @Requirement("RIA-3830")
  @Test
  void shouldAcceptOnlyOneOfTwoSimultaneousReportsAndAnswer409ToTheOther() throws Exception {
    var go = new CountDownLatch(1);
    List<Integer> statuses;
    try (var threads = Executors.newFixedThreadPool(2)) {
      var first =
          threads.submit(() -> {
            go.await();
            return report(RITA, ritasTrip, "{\"description\": \"Brake squeals\"}")
                .andReturn()
                .getResponse()
                .getStatus();
          });
      var second =
          threads.submit(() -> {
            go.await();
            return report(RITA, ritasTrip, "{\"description\": \"Chain slips\"}")
                .andReturn()
                .getResponse()
                .getStatus();
          });
      go.countDown();
      statuses = List.of(first.get(), second.get());
    }

    assertThat(statuses).containsExactlyInAnyOrder(201, 409);
    assertThat(jdbc.queryForObject("select count(*) from maintenance_ticket", Integer.class))
        .isEqualTo(1);
  }

  @Requirement("RIA-3830")
  @Test
  void shouldRefuseATripThatNeverGaveTheGuestTheBike() throws Exception {
    jdbc.update("update trip set status = 'STARTING', started_at = null where id = ?", ritasTrip);

    report(RITA, ritasTrip)
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.title").value("Problem not reportable"));

    assertThat(jdbc.queryForObject("select count(*) from maintenance_ticket", Integer.class))
        .isZero();
  }

  @Requirement("RIA-3830")
  @Test
  void shouldNotReportAProblemOnAnotherGuestsTrip() throws Exception {
    report(RITA, tomasTrip).andExpect(status().isNotFound());

    assertThat(jdbc.queryForObject("select count(*) from maintenance_ticket", Integer.class))
        .isZero();
  }

  @Requirement("RIA-3830")
  @Test
  void shouldRefuseAnEmptyDescriptionWith400() throws Exception {
    report(RITA, ritasTrip, "{\"description\": \"  \"}").andExpect(status().isBadRequest());

    assertThat(jdbc.queryForObject("select count(*) from maintenance_ticket", Integer.class))
        .isZero();
  }

  @Requirement("RIA-3830")
  @Test
  void shouldRefuseAnOperatorWith403() throws Exception {
    report(OPERATOR, ritasTrip).andExpect(status().isForbidden());
  }

  private Map<String, Object> bike(String code) {
    return jdbc.queryForMap("select status, hub_id from vehicle where code = ?", code);
  }
}
