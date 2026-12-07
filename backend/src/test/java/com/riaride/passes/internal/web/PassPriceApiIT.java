package com.riaride.passes.internal.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.riaride.TestcontainersConfiguration;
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
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

// Integration test (Failsafe): GET /api/v1/pass-prices and PUT /api/v1/pass-prices/{passType}
// (RIA-121) through the real security filter chain, with PostgreSQL in Testcontainers. Anyone,
// without logging in, reads the prices the landing page and the guest see; hotel managers and
// admins change the price of a pass type, for every hotel (BR3), and every other role gets 403.
// The seeded prices (V4) are put back after each test, for the other tests sharing the database.
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class PassPriceApiIT {

  private static final String PRICES = "/api/v1/pass-prices";
  private static final String ONE_DAY = PRICES + "/ONE_DAY";
  private static final String PROBLEM_JSON = "application/problem+json";

  private static final String HOTEL_MANAGER = "HOTEL_MANAGER";
  private static final String ADMIN = "ADMIN";

  @Autowired private MockMvc mvc;

  @Autowired private JdbcTemplate jdbc;

  @MockitoBean private JwtDecoder jwtDecoder;

  @BeforeEach
  void tokens() {
    for (var role : List.of(HOTEL_MANAGER, ADMIN, "GUEST", "OPERATOR", "TECHNICIAN")) {
      when(jwtDecoder.decode(role)).thenReturn(jwt(role));
    }
  }

  @AfterEach
  void restoreSeededPrices() {
    jdbc.update(
        """
        update pass_price set price_cents = case pass_type
            when 'ONE_DAY' then 1000 when 'THREE_DAY' then 2500 else 4000 end,
          deposit_cents = 5000
        """);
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

  private static MockHttpServletRequestBuilder as(String role, MockHttpServletRequestBuilder req) {
    return role == null ? req : req.header(HttpHeaders.AUTHORIZATION, "Bearer " + role);
  }

  private static MockHttpServletRequestBuilder change(String path, String json) {
    return put(path).contentType(MediaType.APPLICATION_JSON).content(json);
  }

  private int priceOf(String passType) {
    return jdbc.queryForObject(
        "select price_cents from pass_price where pass_type = ?", Integer.class, passType);
  }

  // Public: the landing page shows the prices before anyone logs in.
  @Requirement("RIA-121")
  @Test
  void shouldGiveTheSeededPricesInPassTypeOrderWithoutAToken() throws Exception {
    mvc.perform(as(null, get(PRICES)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.length()").value(3))
        .andExpect(jsonPath("$[0].passType").value("ONE_DAY"))
        .andExpect(jsonPath("$[0].priceCents").value(1000))
        .andExpect(jsonPath("$[0].depositCents").value(5000))
        .andExpect(jsonPath("$[0].currency").value("EUR"))
        .andExpect(jsonPath("$[1].passType").value("THREE_DAY"))
        .andExpect(jsonPath("$[1].priceCents").value(2500))
        .andExpect(jsonPath("$[2].passType").value("STAY"))
        .andExpect(jsonPath("$[2].priceCents").value(4000));
  }

  @Requirement("RIA-121")
  @ParameterizedTest(name = "the role {0} changes the price of the 1-day pass")
  @ValueSource(strings = {HOTEL_MANAGER, ADMIN})
  void shouldChangeThePriceOfAPassTypeAndKeepTheDeposit(String role) throws Exception {
    mvc.perform(as(role, change(ONE_DAY, "{\"priceCents\": 1200}")))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.passType").value("ONE_DAY"))
        .andExpect(jsonPath("$.priceCents").value(1200))
        .andExpect(jsonPath("$.depositCents").value(5000))
        .andExpect(jsonPath("$.currency").value("EUR"));

    mvc.perform(as(null, get(PRICES))).andExpect(jsonPath("$[0].priceCents").value(1200));
    assertThat(priceOf("THREE_DAY")).isEqualTo(2500);
  }

  @Requirement("RIA-121")
  @ParameterizedTest(name = "the role {0} cannot change a price")
  @ValueSource(strings = {"GUEST", "OPERATOR", "TECHNICIAN"})
  void shouldRefuseOtherRoles(String role) throws Exception {
    mvc.perform(as(role, change(ONE_DAY, "{\"priceCents\": 1200}")))
        .andExpect(status().isForbidden());

    assertThat(priceOf("ONE_DAY")).isEqualTo(1000);
  }

  @Requirement("RIA-121")
  @Test
  void shouldRefuseAChangeWithoutAToken() throws Exception {
    mvc.perform(as(null, change(ONE_DAY, "{\"priceCents\": 1200}")))
        .andExpect(status().isUnauthorized());

    assertThat(priceOf("ONE_DAY")).isEqualTo(1000);
  }

  // The value is never repeated in the problem detail (QA Manual 3.4).
  @Requirement("RIA-121")
  @ParameterizedTest(name = "the body {0} is refused")
  @ValueSource(
      strings = {
        "{\"priceCents\": 0}",
        "{\"priceCents\": -100}",
        "{\"priceCents\": 50001}",
        "{}",
        "{\"priceCents\": null}",
        "{\"priceCents\": \"twelve\"}",
        "{\"priceCents\": 12.5}"
      })
  void shouldRefuseAnInvalidPrice(String json) throws Exception {
    mvc.perform(as(HOTEL_MANAGER, change(ONE_DAY, json)))
        .andExpect(status().isBadRequest())
        .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON))
        .andExpect(jsonPath("$.title").value("Invalid pass price"))
        .andExpect(jsonPath("$['invalid-params'][*].name", hasItem("priceCents")));

    assertThat(priceOf("ONE_DAY")).isEqualTo(1000);
  }

  @Requirement("RIA-121")
  @Test
  void shouldRefuseABodyThatIsNotJson() throws Exception {
    mvc.perform(as(HOTEL_MANAGER, change(ONE_DAY, "not json")))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.title").value("Invalid pass price"));
  }

  @Requirement("RIA-121")
  @Test
  void shouldAnswer404ForAPassTypeThatDoesNotExist() throws Exception {
    mvc.perform(as(HOTEL_MANAGER, change(PRICES + "/WEEK", "{\"priceCents\": 1200}")))
        .andExpect(status().isNotFound())
        .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON))
        .andExpect(jsonPath("$.title").value("Unknown pass type"));
  }
}
