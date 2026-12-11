package com.riaride.accounts.internal.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.riaride.IntegrationTest;
import com.riaride.accounts.internal.domain.StayCodeGenerator;
import java.security.SecureRandom;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

// Integration test (Failsafe): early check-out and cancellation of a stay through the API, with
// PostgreSQL in Testcontainers: the stay and the guest's pass change in one transaction (RIA-1147).
// Today is 30 November 2026 (FixedClockConfiguration).
@IntegrationTest
class ChangeStayApiIT {

  private static final String PROBLEM_JSON = "application/problem+json";
  private static final String MARES_CENTRO = "00000000-0000-0000-0000-000000000001";
  private static final String MARES_PRAIA = "00000000-0000-0000-0000-000000000002";
  private static final String MANAGER_PRAIA = "manager-praia-token";
  private static final String MANAGER_CENTRO = "manager-centro-token";

  @Autowired private MockMvc mvc;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private JwtDecoder jwtDecoder;

  @BeforeEach
  void setUpTokens() {
    when(jwtDecoder.decode(MANAGER_PRAIA)).thenReturn(manager(MANAGER_PRAIA, MARES_PRAIA));
    when(jwtDecoder.decode(MANAGER_CENTRO)).thenReturn(manager(MANAGER_CENTRO, MARES_CENTRO));
  }

  private static Jwt manager(String token, String hotelId) {
    return Jwt.withTokenValue(token)
        .header("alg", "RS256")
        .subject(UUID.randomUUID().toString())
        .issuedAt(Instant.now())
        .expiresAt(Instant.now().plusSeconds(300))
        .claim("realm_access", Map.of("roles", List.of("HOTEL_MANAGER")))
        .claim("hotel_id", hotelId)
        .build();
  }

  private UUID stay(String checkIn, String checkOut) {
    var id = UUID.randomUUID();
    jdbc.update(
        """
        insert into stay (id, hotel_id, guest_name, stay_code, check_in, check_out, status)
        values (?, ?::uuid, 'Rita Almeida', ?, ?::date, ?::date, 'ACTIVE')
        """,
        id,
        MARES_PRAIA,
        new StayCodeGenerator(new SecureRandom()).next().value(),
        checkIn,
        checkOut);
    return id;
  }

  private UUID guestOf(UUID stayId) {
    var id = UUID.randomUUID();
    jdbc.update(
        "insert into guest (id, keycloak_id, stay_id, email, locale) values (?, ?, ?, ?, 'pt')",
        id,
        id.toString(),
        stayId,
        id + "@example.test");
    return id;
  }

  private void activeThreeDayPass(UUID guestId) {
    jdbc.update(
        """
        insert into pass (id, guest_id, pass_type, status, price_cents, deposit_cents,
          deposit_status, activated_at, expires_at, stay_ends_at)
        values (?, ?, 'THREE_DAY', 'ACTIVE', 2500, 5000, 'HELD', '2026-11-29T10:00:00Z',
          '2026-12-02T10:00:00Z', '2026-12-03T00:00:00Z')
        """,
        UUID.randomUUID(),
        guestId);
  }

  private ResultActions change(String token, UUID stayId, String action) throws Exception {
    return mvc.perform(
        post("/api/v1/stays/{id}/{action}", stayId, action)
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + token));
  }

  private Map<String, Object> storedStay(UUID id) {
    return jdbc.queryForMap(
        "select check_out::text as check_out, status from stay where id = ?", id);
  }

  @Requirement("RIA-1147")
  @Test
  void shouldMakeTodayTheCheckOutDayAndEndThePassWithTheStay() throws Exception {
    var stayId = stay("2026-11-28", "2026-12-02");
    var guestId = guestOf(stayId);
    activeThreeDayPass(guestId);

    change(MANAGER_PRAIA, stayId, "check-out")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.checkOut").value("2026-11-30"))
        .andExpect(jsonPath("$.status").value("ACTIVE"));

    assertThat(storedStay(stayId)).containsEntry("check_out", "2026-11-30");
    var pass =
        jdbc.queryForMap("select stay_ends_at, expires_at from pass where guest_id = ?", guestId);
    var endOfToday = Instant.parse("2026-12-01T00:00:00Z");
    assertThat(((Timestamp) pass.get("stay_ends_at")).toInstant()).isEqualTo(endOfToday);
    assertThat(((Timestamp) pass.get("expires_at")).toInstant()).isEqualTo(endOfToday);
  }

  // A guest checked out on the day they checked in: check-out equals check-in.
  @Requirement("RIA-1147")
  @Test
  void shouldCheckOutOnTheCheckInDay() throws Exception {
    var stayId = stay("2026-11-30", "2026-12-02");

    change(MANAGER_PRAIA, stayId, "check-out").andExpect(status().isOk());

    assertThat(storedStay(stayId)).containsEntry("check_out", "2026-11-30");
  }

  @Requirement("RIA-1147")
  @Test
  void shouldCancelAStayThatHasNotStarted() throws Exception {
    var stayId = stay("2026-12-05", "2026-12-08");
    guestOf(stayId);

    change(MANAGER_PRAIA, stayId, "cancel")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("CANCELLED"));

    assertThat(storedStay(stayId)).containsEntry("status", "CANCELLED");
  }

  @Requirement("RIA-1147")
  @Test
  void shouldKeepTheStayWhenItsGuestHasAPass() throws Exception {
    var stayId = stay("2026-12-05", "2026-12-08");
    activeThreeDayPass(guestOf(stayId));

    change(MANAGER_PRAIA, stayId, "cancel")
        .andExpect(status().isConflict())
        .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON))
        .andExpect(jsonPath("$.title").value("Stay has a pass"));

    assertThat(storedStay(stayId)).containsEntry("status", "ACTIVE");
  }

  @Requirement("RIA-1147")
  @Test
  void shouldRefuseTheManagerOfAnotherHotel() throws Exception {
    var stayId = stay("2026-11-28", "2026-12-02");

    change(MANAGER_CENTRO, stayId, "check-out")
        .andExpect(status().isForbidden())
        .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON));
    change(MANAGER_CENTRO, stayId, "cancel").andExpect(status().isForbidden());

    assertThat(storedStay(stayId)).containsEntry("check_out", "2026-12-02");
  }

  @Requirement("RIA-1147")
  @Test
  void shouldRefuseChangesThatDoNotFitTheStaysDates() throws Exception {
    change(MANAGER_PRAIA, stay("2026-12-05", "2026-12-08"), "check-out")
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.title").value("Stay not in progress"));
    change(MANAGER_PRAIA, stay("2026-11-30", "2026-12-02"), "cancel")
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.title").value("Stay already started"));
    change(MANAGER_PRAIA, UUID.randomUUID(), "cancel")
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.title").value("Stay not found"));
  }
}
