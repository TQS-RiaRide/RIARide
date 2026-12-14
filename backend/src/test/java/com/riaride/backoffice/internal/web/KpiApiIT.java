package com.riaride.backoffice.internal.web;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.riaride.IntegrationTest;
import com.riaride.TestRows;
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
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

// Integration test (Failsafe): GET /api/v1/kpis (RIA-122) through the real security filter chain,
// on a representative October 2026 in PostgreSQL (Testcontainers). The fixed clock is 30 November,
// so last month is October, which has 745 hours in Lisbon. Marés Salinas has 2 bikes in its fleet
// all month, 62 one-hour trips started at its hub (ended at a tourist spot), one repair within the
// 24-hour deadline (4 h) and one late (72 h); Marés Centro has 1 idle bike. A trip started at a
// tourist spot counts for no hotel, even when it ends at a hotel's hub.
@Requirement("RIA-122")
@IntegrationTest
class KpiApiIT {

  private static final String PROBLEM_JSON = "application/problem+json";
  private static final String MARES_SALINAS = "00000000-0000-0000-0000-000000000003";
  private static final String SALINAS_MANAGER = "salinas-manager-token";
  private static final String MANAGER_WITHOUT_HOTEL = "manager-without-hotel-token";
  private static final String ADMIN = "admin-token";
  private static final Instant OCT_1 = Instant.parse("2026-10-01T08:00:00Z");
  private static final Instant REGISTERED = Instant.parse("2026-09-01T08:00:00Z");

  @Autowired private MockMvc mvc;

  @Autowired private JdbcTemplate jdbc;

  @Autowired private JwtDecoder jwtDecoder;

  private UUID bike401;
  private UUID bike101;
  private UUID pass;
  private UUID salinasHub;
  private UUID centroHub;

  @BeforeEach
  void representativeOctober() {
    when(jwtDecoder.decode(SALINAS_MANAGER))
        .thenReturn(jwt(SALINAS_MANAGER, "HOTEL_MANAGER", MARES_SALINAS));
    when(jwtDecoder.decode(MANAGER_WITHOUT_HOTEL))
        .thenReturn(jwt(MANAGER_WITHOUT_HOTEL, "HOTEL_MANAGER", null));
    when(jwtDecoder.decode(ADMIN)).thenReturn(jwt(ADMIN, "ADMIN", null));
    for (var role : List.of("GUEST", "OPERATOR", "TECHNICIAN")) {
      when(jwtDecoder.decode(role)).thenReturn(jwt(role, role, MARES_SALINAS));
    }
    UUID salinas = TestRows.hotelHub(jdbc, "Marés Salinas", MARES_SALINAS);
    UUID centro = TestRows.hotelHub(jdbc, "Marés Centro", TestRows.MARES_CENTRO);
    bike401 = TestRows.vehicle(jdbc, "EB-401", "AVAILABLE", salinas, REGISTERED);
    TestRows.vehicle(jdbc, "EB-402", "AVAILABLE", salinas, REGISTERED);
    bike101 = TestRows.vehicle(jdbc, "EB-101", "AVAILABLE", centro, REGISTERED);
    salinasHub = salinas;
    centroHub = centro;
    pass =
        TestRows.pass(jdbc, TestRows.guest(jdbc, "KPIAPI12", "kpi.api@example.test"), "INACTIVE");
    for (var day = 0; day < 31; day++) {
      Instant morning = OCT_1.plus(Duration.ofDays(day));
      for (var trip = 0; trip < 2; trip++) {
        Instant start = morning.plus(Duration.ofHours(trip * 2L));
        // A round trip: the bike is back at Marés Salinas, where it spends the month (RIA-1130).
        TestRows.endedTrip(jdbc, pass, bike401, salinas, start, start.plus(Duration.ofHours(1)));
      }
    }
    UUID farol = TestRows.touristSpot(jdbc, "Farol da Barra", 10);
    Instant oct20 = Instant.parse("2026-10-20T08:00:00Z");
    TestRows.endedTrip(jdbc, pass, bike401, farol, salinas, oct20, oct20.plus(Duration.ofHours(1)));
    Instant oct10 = Instant.parse("2026-10-10T00:00:00Z");
    TestRows.ticket(jdbc, bike401, oct10, oct10.plus(Duration.ofHours(72)));
    // Opened once the bike is back from the trip from the tourist spot.
    Instant oct21 = Instant.parse("2026-10-21T08:00:00Z");
    TestRows.ticket(jdbc, bike401, oct21, oct21.plus(Duration.ofHours(4)));
  }

  @AfterEach
  void cleanUp() {
    for (var table :
        List.of(
            "trip",
            "reservation",
            "maintenance_ticket",
            "pass",
            "guest",
            "stay",
            "vehicle",
            "hub")) {
      jdbc.update("delete from " + table);
    }
  }

  private static Jwt jwt(String token, String role, String hotelId) {
    var builder =
        Jwt.withTokenValue(token)
            .header("alg", "RS256")
            .subject(UUID.randomUUID().toString())
            .issuedAt(Instant.now())
            .expiresAt(Instant.now().plusSeconds(300))
            .claim("realm_access", Map.of("roles", List.of(role)));
    if (hotelId != null) {
      builder.claim("hotel_id", hotelId);
    }
    return builder.build();
  }

  private ResultActions getKpis(String token, String query) throws Exception {
    var request = get("/api/v1/kpis" + query);
    if (token != null) {
      request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
    }
    return mvc.perform(request);
  }

  // The acceptance criterion: last month's four indicators, for the manager's hotel.
  @Test
  void shouldShowTheManagerLastMonthsFourIndicatorsForTheirHotel() throws Exception {
    getKpis(SALINAS_MANAGER, "")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.month").value("2026-10"))
        .andExpect(jsonPath("$.hotels.length()").value(1))
        .andExpect(jsonPath("$.hotels[0].hotelId").value(MARES_SALINAS))
        .andExpect(jsonPath("$.hotels[0].hotelName").value("Marés Salinas"))
        .andExpect(jsonPath("$.hotels[0].trips").value(62))
        .andExpect(jsonPath("$.hotels[0].utilizationPct").value(4.2))
        .andExpect(jsonPath("$.hotels[0].availabilityPct").value(50.0))
        .andExpect(jsonPath("$.hotels[0].tripsPerDay").value(2.0))
        .andExpect(jsonPath("$.hotels[0].avgHoursToRepair").value(38.0));
  }

  // RIA-1130: EB-101 spent October at Marés Centro and was ridden to Marés Salinas in November,
  // after October closed. October stays as it was: Marés Salinas still has two bikes in it.
  @Test
  void shouldKeepAClosedMonthWhenABikeMovesToAnotherHotelsHubLater() throws Exception {
    Instant nov2 = Instant.parse("2026-11-02T10:00:00Z");
    TestRows.endedTrip(
        jdbc, pass, bike101, centroHub, salinasHub, nov2, nov2.plus(Duration.ofMinutes(20)));
    jdbc.update("update vehicle set hub_id = ? where id = ?", salinasHub, bike101);

    getKpis(SALINAS_MANAGER, "")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.month").value("2026-10"))
        .andExpect(jsonPath("$.hotels[0].utilizationPct").value(4.2))
        .andExpect(jsonPath("$.hotels[0].availabilityPct").value(50.0));
  }

  // While a bike is ridden it still counts for the hotel it left from, so its tickets do too.
  @Test
  void shouldCountABikeInUseForTheHotelItLeftFrom() throws Exception {
    jdbc.update("update vehicle set status = 'IN_USE', hub_id = null where id = ?", bike401);
    TestRows.tripInUse(jdbc, pass, bike401, salinasHub, Instant.parse("2026-11-29T10:00:00Z"));

    getKpis(SALINAS_MANAGER, "")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.hotels[0].utilizationPct").value(4.2))
        .andExpect(jsonPath("$.hotels[0].availabilityPct").value(50.0))
        .andExpect(jsonPath("$.hotels[0].avgHoursToRepair").value(38.0));
  }

  @Test
  void shouldShowTheAdminEveryHotelOfTheGroup() throws Exception {
    getKpis(ADMIN, "")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.hotels.length()").value(3))
        .andExpect(jsonPath("$.hotels[0].hotelName").value("Marés Centro"))
        .andExpect(jsonPath("$.hotels[0].trips").value(0))
        .andExpect(jsonPath("$.hotels[0].availabilityPct").value(100.0))
        .andExpect(jsonPath("$.hotels[0].tripsPerDay").value(0.0))
        .andExpect(jsonPath("$.hotels[1].hotelName").value("Marés Praia"))
        .andExpect(jsonPath("$.hotels[1].availabilityPct").value(100.0));
  }

  @Test
  void shouldGiveZeroAndFullAvailabilityForAMonthWithNoActivity() throws Exception {
    getKpis(SALINAS_MANAGER, "?month=2026-09")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.month").value("2026-09"))
        .andExpect(jsonPath("$.hotels[0].utilizationPct").value(0.0))
        .andExpect(jsonPath("$.hotels[0].trips").value(0))
        .andExpect(jsonPath("$.hotels[0].availabilityPct").value(100.0))
        .andExpect(jsonPath("$.hotels[0].tripsPerDay").value(0.0))
        .andExpect(jsonPath("$.hotels[0].avgHoursToRepair").value(0.0));
  }

  // The current month, up to the clock: 15 one-hour trips over the 30 days begun by 30 November.
  @Test
  @Requirement("RIA-1151")
  void shouldShowTheCurrentMonthSoFar() throws Exception {
    UUID salinas =
        jdbc.queryForObject("select id from hub where name = 'Marés Salinas'", UUID.class);
    UUID bike = jdbc.queryForObject("select id from vehicle where code = 'EB-402'", UUID.class);
    UUID pass = jdbc.queryForObject("select id from pass", UUID.class);
    Instant nov2 = Instant.parse("2026-11-02T08:00:00Z");
    for (var day = 0; day < 15; day++) {
      Instant start = nov2.plus(Duration.ofDays(day));
      TestRows.endedTrip(
          jdbc, pass, bike, salinas, salinas, start, start.plus(Duration.ofHours(1)));
    }

    getKpis(SALINAS_MANAGER, "?month=2026-11")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.month").value("2026-11"))
        .andExpect(jsonPath("$.hotels[0].trips").value(15))
        .andExpect(jsonPath("$.hotels[0].tripsPerDay").value(0.5))
        .andExpect(jsonPath("$.hotels[0].utilizationPct").value(1.1));
  }

  @Test
  void shouldShowAManagerWithoutAHotelNoHotels() throws Exception {
    getKpis(MANAGER_WITHOUT_HOTEL, "")
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.hotels.length()").value(0));
  }

  @ParameterizedTest(name = "month={0} is refused")
  @ValueSource(strings = {"2026-12", "2027-01", "2026-13", "october", "2026-1"})
  void shouldRefuseAMonthThatHasNotStartedOrIsNotValid(String month) throws Exception {
    getKpis(ADMIN, "?month=" + month)
        .andExpect(status().isBadRequest())
        .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON))
        .andExpect(jsonPath("$.invalid-params[0].name").value("month"));
  }

  @ParameterizedTest(name = "{0} cannot see the KPIs")
  @ValueSource(strings = {"GUEST", "OPERATOR", "TECHNICIAN"})
  void shouldRefuseOtherRoles(String role) throws Exception {
    getKpis(role, "").andExpect(status().isForbidden());
  }

  @Test
  void shouldRefuseAnAnonymousCaller() throws Exception {
    getKpis(null, "").andExpect(status().isUnauthorized());
  }
}
