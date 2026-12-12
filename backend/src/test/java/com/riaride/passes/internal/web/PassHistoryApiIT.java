package com.riaride.passes.internal.web;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.riaride.IntegrationTest;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.web.servlet.MockMvc;

// Integration test (Failsafe): GET /api/v1/passes through the real security filter chain, with
// PostgreSQL in Testcontainers (bug RIA-1140). A guest reads every pass they bought, closed ones
// included, newest first, with what happened to each deposit (BR5), and never another guest's.
@IntegrationTest
class PassHistoryApiIT {

  private static final String MARES_CENTRO = "00000000-0000-0000-0000-000000000001";
  private static final String RITA = "rita-token";
  private static final String TOMAS = "tomas-token";
  private static final String RITA_SUBJECT = UUID.randomUUID().toString();
  private static final String TOMAS_SUBJECT = UUID.randomUUID().toString();
  private static final Instant STAY_ENDS = Instant.parse("2026-12-03T00:00:00Z");
  private static final Instant FIRST_PURCHASE = Instant.parse("2026-11-28T09:00:00Z");

  @Autowired private MockMvc mvc;

  @Autowired private JdbcTemplate jdbc;

  @Autowired private JwtDecoder jwtDecoder;

  private UUID ritasGuest;

  @BeforeEach
  void twoGuests() {
    when(jwtDecoder.decode(RITA)).thenReturn(jwt(RITA, RITA_SUBJECT));
    when(jwtDecoder.decode(TOMAS)).thenReturn(jwt(TOMAS, TOMAS_SUBJECT));
    ritasGuest = guest(RITA_SUBJECT, "HSAA2345", "rita.almeida@example.test");
    guest(TOMAS_SUBJECT, "HSAB2345", "tomas.ferreira@example.test");
  }

  @AfterEach
  void cleanUp() {
    jdbc.update("delete from pass");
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

  private UUID guest(String subject, String stayCode, String email) {
    var stay = UUID.randomUUID();
    jdbc.update(
        """
        insert into stay (id, hotel_id, guest_name, stay_code, check_in, check_out, status)
        values (?, ?::uuid, 'Synthetic Guest', ?, date '2026-11-28', date '2026-12-02', 'ACTIVE')
        """,
        stay,
        MARES_CENTRO,
        stayCode);
    var guest = UUID.randomUUID();
    jdbc.update(
        "insert into guest (id, keycloak_id, stay_id, email, locale) values (?, ?, ?, ?, 'pt')",
        guest,
        subject,
        stay,
        email);
    return guest;
  }

  // A pass of Rita's bought the given number of days after the first, with its deposit state.
  private void pass(String status, String depositStatus, Integer refundedCents, int day) {
    jdbc.update(
        """
        insert into pass (id, guest_id, pass_type, status, price_cents, deposit_cents,
                          deposit_status, deposit_refunded_cents, stay_ends_at, created_at)
        values (?, ?, 'ONE_DAY', ?, 900, 5000, ?, ?, ?, ?)
        """,
        UUID.randomUUID(),
        ritasGuest,
        status,
        depositStatus,
        refundedCents,
        Timestamp.from(STAY_ENDS),
        Timestamp.from(FIRST_PURCHASE.plusSeconds(86_400L * day)));
  }

  @Requirement("RIA-118")
  @Test
  void shouldListEveryPassOfTheGuestNewestFirstWithItsDepositState() throws Exception {
    pass("CLOSED", "REFUND_FAILED", 0, 0);
    pass("CLOSED", "WITHHELD", 0, 1);
    pass("CLOSED", "REFUNDED", 4600, 2);
    pass("INACTIVE", "HELD", null, 3);

    mvc.perform(get("/api/v1/passes").header(HttpHeaders.AUTHORIZATION, "Bearer " + RITA))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.length()").value(4))
        .andExpect(jsonPath("$[0].status").value("INACTIVE"))
        .andExpect(jsonPath("$[0].depositStatus").value("HELD"))
        .andExpect(jsonPath("$[0].depositRefundedCents").doesNotExist())
        .andExpect(jsonPath("$[1].status").value("CLOSED"))
        .andExpect(jsonPath("$[1].priceCents").value(900))
        .andExpect(jsonPath("$[1].depositCents").value(5000))
        .andExpect(jsonPath("$[1].currency").value("EUR"))
        .andExpect(jsonPath("$[1].depositStatus").value("REFUNDED"))
        .andExpect(jsonPath("$[1].depositRefundedCents").value(4600))
        .andExpect(jsonPath("$[2].depositStatus").value("WITHHELD"))
        .andExpect(jsonPath("$[3].depositStatus").value("REFUND_FAILED"));
  }

  @Requirement("RIA-118")
  @Test
  void shouldNeverListAnotherGuestsPasses() throws Exception {
    pass("CLOSED", "REFUNDED", 5000, 0);

    mvc.perform(get("/api/v1/passes").header(HttpHeaders.AUTHORIZATION, "Bearer " + TOMAS))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.length()").value(0));
  }
}
