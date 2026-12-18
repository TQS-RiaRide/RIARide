package com.riaride.accounts.internal.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.riaride.FixedClockConfiguration;
import com.riaride.TestcontainersConfiguration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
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

// Integration test (Failsafe): a returning guest reads and adds a stay through the real security
// filter chain and PostgreSQL. Today is fixed at 30 November 2026 in Vila Ria.
@SpringBootTest
@AutoConfigureMockMvc
@Import({TestcontainersConfiguration.class, FixedClockConfiguration.class})
@ExtendWith(OutputCaptureExtension.class)
class AddStayApiIT {

  private static final String CURRENT = "/api/v1/guests/me/stay";
  private static final String STAYS = "/api/v1/guests/me/stays";
  private static final String PROBLEM_JSON = "application/problem+json";
  private static final String MARES_CENTRO = "00000000-0000-0000-0000-000000000001";
  private static final String RITA = "rita-token";
  private static final String TOMAS = "tomas-token";
  private static final String NEW_CODE = "K7M3Q9TX";

  @Autowired private MockMvc mvc;

  @Autowired private JdbcTemplate jdbc;

  @MockitoBean private JwtDecoder jwtDecoder;

  private UUID rita;
  private UUID tomas;

  @BeforeEach
  void twoReturningGuests() {
    when(jwtDecoder.decode(RITA)).thenReturn(jwt(RITA, "rita-subject"));
    when(jwtDecoder.decode(TOMAS)).thenReturn(jwt(TOMAS, "tomas-subject"));
    rita = guest("rita-subject", "RTAA2345", "rita.almeida@example.test");
    tomas = guest("tomas-subject", "TMAA2345", "tomas.ferreira@example.test");
  }

  @AfterEach
  void cleanUp() {
    jdbc.update("delete from guest");
    jdbc.update("delete from stay");
  }

  private static Jwt jwt(String token, String subject) {
    return Jwt.withTokenValue(token)
        .header("alg", "RS256")
        .subject(subject)
        .issuedAt(Instant.now())
        .expiresAt(Instant.now().plusSeconds(300))
        .claim("realm_access", Map.of("roles", List.of("GUEST")))
        .build();
  }

  private UUID stay(String code, String checkIn, String checkOut, String status) {
    var id = UUID.randomUUID();
    jdbc.update(
        """
        insert into stay (id, hotel_id, guest_name, stay_code, check_in, check_out, status)
        values (?, ?::uuid, 'Synthetic Guest', ?, ?::date, ?::date, ?)
        """,
        id,
        MARES_CENTRO,
        code,
        checkIn,
        checkOut,
        status);
    return id;
  }

  private UUID activeStay() {
    return stay(NEW_CODE, "2026-11-29", "2026-12-03", "ACTIVE");
  }

  private UUID guest(String subject, String stayCode, String email) {
    var stayId = stay(stayCode, "2026-11-10", "2026-11-14", "ACTIVE");
    var id = UUID.randomUUID();
    jdbc.update(
        "insert into guest (id, keycloak_id, stay_id, email, locale) values (?, ?, ?, ?, 'pt')",
        id,
        subject,
        stayId,
        email);
    return id;
  }

  private UUID stayOf(UUID guestId) {
    return jdbc.queryForObject("select stay_id from guest where id = ?", UUID.class, guestId);
  }

  private ResultActions add(String token, String json) throws Exception {
    return mvc.perform(
        post(STAYS)
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
            .contentType(MediaType.APPLICATION_JSON)
            .content(json));
  }

  private static String code(String stayCode) {
    return "{\"stayCode\": \"%s\"}".formatted(stayCode);
  }

  private ResultActions current(String token) throws Exception {
    return mvc.perform(get(CURRENT).header(HttpHeaders.AUTHORIZATION, "Bearer " + token));
  }

  private void expectProblem(ResultActions result, int expected, String title) throws Exception {
    result
        .andExpect(status().is(expected))
        .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON))
        .andExpect(jsonPath("$.title").value(title));
  }

  @Requirement("RIA-1142")
  @Test
  void shouldSayThatTheEarlierStayHasEnded() throws Exception {
    current(RITA)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.checkIn").value("2026-11-10"))
        .andExpect(jsonPath("$.checkOut").value("2026-11-14"))
        .andExpect(jsonPath("$.ended").value(true));
  }

  @Requirement("RIA-1142")
  @Test
  void shouldLinkOnlyTheCallersAccountToTheNewStay(CapturedOutput output) throws Exception {
    var stayId = activeStay();
    var tomasStay = stayOf(tomas);

    add(RITA, "{\"stayCode\": \"k7m3q9tx\", \"guestId\": \"%s\"}".formatted(tomas))
        .andExpect(status().isCreated())
        .andExpect(header().string(HttpHeaders.LOCATION, "http://localhost" + CURRENT))
        .andExpect(jsonPath("$.checkIn").value("2026-11-29"))
        .andExpect(jsonPath("$.checkOut").value("2026-12-03"))
        .andExpect(jsonPath("$.ended").value(false));

    assertThat(stayOf(rita)).isEqualTo(stayId);
    assertThat(stayOf(tomas)).isEqualTo(tomasStay);
    assertThat(output).doesNotContain(NEW_CODE).doesNotContain("k7m3q9tx");
  }

  @Requirement("RIA-1142")
  @Test
  void shouldRefuseAnUnknownCode() throws Exception {
    expectProblem(add(RITA, code("ZZZZ2222")), 422, "Invalid stay code");
  }

  @Requirement("RIA-1142")
  @Test
  void shouldRefuseACodeAnotherAccountUsesWithTheSameAnswerAsAnUnknownOne() throws Exception {
    var stayId = activeStay();
    jdbc.update("update guest set stay_id = ? where id = ?", stayId, tomas);

    expectProblem(add(RITA, code(NEW_CODE)), 422, "Invalid stay code");
  }

  @Requirement("RIA-1142")
  @Test
  void shouldRefuseAStayTheHotelCheckedOut() throws Exception {
    stay(NEW_CODE, "2026-11-29", "2026-12-03", "CHECKED_OUT");

    expectProblem(add(RITA, code(NEW_CODE)), 422, "Stay already ended");
  }

  @Requirement("RIA-1142")
  @Test
  void shouldRefuseAStayThatHasNotStartedWithItsCheckInDay() throws Exception {
    stay(NEW_CODE, "2026-12-01", "2026-12-03", "ACTIVE");

    var result = add(RITA, code(NEW_CODE));

    expectProblem(result, 422, "Stay not started");
    result.andExpect(jsonPath("$.checkIn").value("2026-12-01"));
  }

  @Requirement("RIA-1142")
  @Test
  void shouldRefuseWhileTheCurrentStayHasNotEnded() throws Exception {
    activeStay();
    add(RITA, code(NEW_CODE)).andExpect(status().isCreated());
    stay("QQQQ2345", "2026-11-29", "2026-12-03", "ACTIVE");

    expectProblem(add(RITA, code("QQQQ2345")), 409, "Current stay not ended");
  }

  @Requirement("RIA-1142")
  @Test
  void shouldRefuseABlankCode() throws Exception {
    add(RITA, code(" "))
        .andExpect(status().isBadRequest())
        .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON));
  }

  @Requirement("RIA-1142")
  @Test
  void shouldAnswer404ToAGuestRoleWithoutAGuestAccount() throws Exception {
    when(jwtDecoder.decode("nobody-token")).thenReturn(jwt("nobody-token", "nobody-subject"));

    expectProblem(current("nobody-token"), 404, "Guest account not found");
    expectProblem(add("nobody-token", code(NEW_CODE)), 404, "Guest account not found");
  }

  @Requirement("RIA-1142")
  @Test
  void shouldGiveACodeToOnlyOneOfTwoGuestsAddingItAtOnce() throws Exception {
    var stayId = activeStay();
    var start = new CountDownLatch(1);
    var statuses = new ArrayList<Integer>();

    try (var executor = Executors.newFixedThreadPool(2)) {
      var requests = new ArrayList<Future<Integer>>();
      for (var token : List.of(RITA, TOMAS)) {
        requests.add(
            executor.submit(() -> {
              start.await();
              return add(token, code(NEW_CODE)).andReturn().getResponse().getStatus();
            }));
      }
      start.countDown();
      for (var request : requests) {
        statuses.add(request.get());
      }
    }

    // The loser sees the code as used (422) or loses on the unique constraint (409).
    assertThat(statuses).containsOnlyOnce(201).allMatch(s -> s == 201 || s == 409 || s == 422);
    assertThat(
            jdbc.queryForObject(
                "select count(*) from guest where stay_id = ?", Integer.class, stayId))
        .isEqualTo(1);
  }
}
