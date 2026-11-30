package com.riaride.accounts.internal.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.riaride.TestcontainersConfiguration;
import com.riaride.accounts.Technician;
import com.riaride.accounts.TechnicianDirectory;
import com.riaride.accounts.TechnicianDirectoryUnavailableException;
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

// Integration test (Failsafe): GET /api/v1/technicians (RIA-93), the technicians an operator or
// admin can give a ticket to, through the real security filter chain. Only the JwtDecoder and the
// TechnicianDirectory (tested against Keycloak in KeycloakTechnicianDirectoryIT) are replaced.
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class TechniciansApiIT {

  private static final String TECHNICIANS = "/api/v1/technicians";
  private static final String PROBLEM_JSON = "application/problem+json";
  private static final String BRUNO = "3f2b8c1e-5d4a-4e6f-9a7b-1c2d3e4f5a6b";
  private static final String CARLA = "8a9b0c1d-2e3f-4a5b-8c6d-7e8f9a0b1c2d";

  @Autowired private MockMvc mvc;

  @MockitoBean private JwtDecoder jwtDecoder;

  @MockitoBean private TechnicianDirectory technicians;

  @BeforeEach
  void tokens() {
    for (var role : List.of("GUEST", "OPERATOR", "ADMIN", "HOTEL_MANAGER", "TECHNICIAN")) {
      when(jwtDecoder.decode(role)).thenReturn(jwt(role));
    }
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

  @Requirement("RIA-93")
  @ParameterizedTest
  @ValueSource(strings = {"OPERATOR", "ADMIN"})
  void shouldListTheTechniciansInTheDirectorysOrder(String role) throws Exception {
    when(technicians.technicians())
        .thenReturn(
            List.of(new Technician(BRUNO, "Bruno Costa"), new Technician(CARLA, "Carla Dias")));

    mvc.perform(get(TECHNICIANS).header(HttpHeaders.AUTHORIZATION, "Bearer " + role))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.length()").value(2))
        .andExpect(jsonPath("$[0].id").value(BRUNO))
        .andExpect(jsonPath("$[0].name").value("Bruno Costa"))
        .andExpect(jsonPath("$[1].id").value(CARLA))
        .andExpect(jsonPath("$[1].name").value("Carla Dias"));
  }

  @Requirement("RIA-93")
  @Test
  void shouldAnswerAnEmptyListWhenThereAreNoTechnicians() throws Exception {
    when(technicians.technicians()).thenReturn(List.of());

    mvc.perform(get(TECHNICIANS).header(HttpHeaders.AUTHORIZATION, "Bearer OPERATOR"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.length()").value(0));
  }

  @Requirement("RIA-93")
  @ParameterizedTest
  @ValueSource(strings = {"GUEST", "HOTEL_MANAGER", "TECHNICIAN"})
  void shouldRefuseOtherRolesWithoutAskingTheDirectory(String role) throws Exception {
    mvc.perform(get(TECHNICIANS).header(HttpHeaders.AUTHORIZATION, "Bearer " + role))
        .andExpect(status().isForbidden());

    verifyNoInteractions(technicians);
  }

  @Requirement("RIA-93")
  @Test
  void shouldRequireAToken() throws Exception {
    mvc.perform(get(TECHNICIANS)).andExpect(status().isUnauthorized());

    verifyNoInteractions(technicians);
  }

  // The detail is generic: the directory's message (an HTTP status or exception classes) is
  // logged, never returned.
  @Requirement("RIA-93")
  @Test
  void shouldAnswer503WhenTheIdentityProviderIsUnavailable() throws Exception {
    when(technicians.technicians())
        .thenThrow(
            new TechnicianDirectoryUnavailableException(
                "The Keycloak Admin API answered HTTP 403", null));

    var body =
        mvc.perform(get(TECHNICIANS).header(HttpHeaders.AUTHORIZATION, "Bearer OPERATOR"))
            .andExpect(status().isServiceUnavailable())
            .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON))
            .andExpect(jsonPath("$.status").value(503))
            .andReturn()
            .getResponse()
            .getContentAsString();

    assertThat(body).doesNotContain("Keycloak").doesNotContain("403");
  }
}
