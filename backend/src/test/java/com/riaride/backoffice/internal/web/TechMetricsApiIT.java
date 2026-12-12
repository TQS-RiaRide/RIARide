package com.riaride.backoffice.internal.web;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.riaride.TestcontainersConfiguration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

// Integration test (Failsafe): GET /api/v1/tech-metrics (RIA-123) through the real security filter
// chain: hotel managers and admins read the platform's API latency, error rate and telemetry lag.
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class TechMetricsApiIT {

  private static final String MANAGER = "manager-token";
  private static final String ADMIN = "admin-token";

  @Autowired private MockMvc mvc;

  @MockitoBean private JwtDecoder jwtDecoder;

  @BeforeEach
  void tokens() {
    when(jwtDecoder.decode(MANAGER)).thenReturn(jwt(MANAGER, "HOTEL_MANAGER"));
    when(jwtDecoder.decode(ADMIN)).thenReturn(jwt(ADMIN, "ADMIN"));
    for (var role : List.of("GUEST", "OPERATOR", "TECHNICIAN")) {
      when(jwtDecoder.decode(role)).thenReturn(jwt(role, role));
    }
  }

  private static Jwt jwt(String token, String role) {
    return Jwt.withTokenValue(token)
        .header("alg", "RS256")
        .subject(UUID.randomUUID().toString())
        .issuedAt(Instant.now())
        .expiresAt(Instant.now().plusSeconds(300))
        .claim("realm_access", Map.of("roles", List.of(role)))
        .build();
  }

  private ResultActions getMetrics(String token) throws Exception {
    var request = get("/api/v1/tech-metrics");
    if (token != null) {
      request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
    }
    return mvc.perform(request);
  }

  @ParameterizedTest(name = "{0} sees the technical metrics")
  @Requirement("RIA-123")
  @ValueSource(strings = {MANAGER, ADMIN})
  void shouldShowTheThreeMetricsToManagersAndAdmins(String token) throws Exception {
    getMetrics(token)
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.apiP95Ms").isNumber())
        .andExpect(jsonPath("$.errorRatePct").isNumber())
        .andExpect(jsonPath("$.serverErrors").isNumber())
        .andExpect(jsonPath("$.telemetryLagSeconds").isNumber());
  }

  @ParameterizedTest(name = "{0} cannot see the technical metrics")
  @Requirement("RIA-123")
  @ValueSource(strings = {"GUEST", "OPERATOR", "TECHNICIAN"})
  void shouldRefuseOtherRoles(String role) throws Exception {
    getMetrics(role).andExpect(status().isForbidden());
  }

  @Test
  @Requirement("RIA-123")
  void shouldRefuseAnAnonymousCaller() throws Exception {
    getMetrics(null).andExpect(status().isUnauthorized());
  }
}
