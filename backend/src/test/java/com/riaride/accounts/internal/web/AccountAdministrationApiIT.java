package com.riaride.accounts.internal.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.jayway.jsonpath.JsonPath;
import com.riaride.TestcontainersConfiguration;
import com.riaride.accounts.internal.application.Account;
import com.riaride.accounts.internal.application.AccountDirectory;
import com.riaride.accounts.internal.application.IdentityProviderUnavailableException;
import com.riaride.accounts.internal.domain.Role;
import com.riaride.accounts.internal.domain.RoleChange;
import java.time.Instant;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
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
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

// Integration test (Failsafe): the admin's account endpoints (RIA-113) through the real security
// filter chain, controller and service. Only the JwtDecoder and the AccountDirectory (tested
// against Keycloak in KeycloakAccountDirectoryIT) are replaced. The token's subject is the
// caller's Keycloak id, so the self-lockout rules see who is acting.
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class AccountAdministrationApiIT {

  private static final String ACCOUNTS = "/api/v1/admin/accounts";
  private static final String PROBLEM_JSON = "application/problem+json";
  private static final String ADMIN_ID = "9a0e8b8c-3c39-4f43-8a3b-6c7b0e6a1f01";
  private static final String BRUNO_ID = "3f2b8c1e-5d4a-4e6f-9a7b-1c2d3e4f5a6b";

  private static final Account BRUNO =
      new Account(
          BRUNO_ID,
          "bruno.costa",
          "Bruno Costa",
          "bruno.costa@rodaleve.test",
          true,
          EnumSet.of(Role.OPERATOR));

  @Autowired private MockMvc mvc;

  @MockitoBean private JwtDecoder jwtDecoder;

  @MockitoBean private AccountDirectory directory;

  @BeforeEach
  void tokens() {
    when(directory.find(ADMIN_ID))
        .thenReturn(
            Optional.of(
                new Account(ADMIN_ID, "ana", "Ana Admin", null, true, EnumSet.of(Role.ADMIN))));
    for (var role : List.of("GUEST", "OPERATOR", "ADMIN", "HOTEL_MANAGER", "TECHNICIAN")) {
      when(jwtDecoder.decode(role)).thenReturn(jwt(role));
    }
  }

  private static Jwt jwt(String role) {
    return Jwt.withTokenValue(role)
        .header("alg", "RS256")
        .subject(role.equals("ADMIN") ? ADMIN_ID : BRUNO_ID)
        .issuedAt(Instant.now())
        .expiresAt(Instant.now().plusSeconds(300))
        .claim("realm_access", Map.of("roles", List.of(role)))
        .build();
  }

  private static String bearer(String role) {
    return "Bearer " + role;
  }

  @Requirement("RIA-113")
  @Test
  void shouldListTheAccountsThatMatchTheSearch() throws Exception {
    when(directory.search("bruno", 0, 50)).thenReturn(List.of(BRUNO));

    mvc.perform(
            get(ACCOUNTS)
                .param("search", "bruno")
                .header(HttpHeaders.AUTHORIZATION, bearer("ADMIN")))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.length()").value(1))
        .andExpect(jsonPath("$[0].id").value(BRUNO_ID))
        .andExpect(jsonPath("$[0].username").value("bruno.costa"))
        .andExpect(jsonPath("$[0].name").value("Bruno Costa"))
        .andExpect(jsonPath("$[0].email").value("bruno.costa@rodaleve.test"))
        .andExpect(jsonPath("$[0].active").value(true))
        .andExpect(jsonPath("$[0].roles[0]").value("OPERATOR"));
  }

  @Requirement("RIA-113")
  @ParameterizedTest
  @ValueSource(strings = {"first=-1", "max=0", "max=101"})
  void shouldRejectAPageOutOfBounds(String query) throws Exception {
    var parts = query.split("=");
    mvc.perform(
            get(ACCOUNTS)
                .param(parts[0], parts[1])
                .header(HttpHeaders.AUTHORIZATION, bearer("ADMIN")))
        .andExpect(status().isBadRequest())
        .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON));

    verifyNoInteractions(directory);
  }

  @Requirement("RIA-113")
  @Test
  void shouldGiveTheTechnicianRole() throws Exception {
    when(directory.find(BRUNO_ID)).thenReturn(Optional.of(BRUNO));

    mvc.perform(
            put(ACCOUNTS + "/" + BRUNO_ID + "/roles")
                .header(HttpHeaders.AUTHORIZATION, bearer("ADMIN"))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"roles\": [\"OPERATOR\", \"TECHNICIAN\"]}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.id").value(BRUNO_ID))
        .andExpect(jsonPath("$.roles.length()").value(2));

    verify(directory).changeRoles(BRUNO_ID, new RoleChange(Set.of(Role.TECHNICIAN), Set.of()));
  }

  @Requirement("RIA-113")
  @Test
  void shouldAnswer400ForARoleThatIsNotGivenHere() throws Exception {
    when(directory.find(BRUNO_ID)).thenReturn(Optional.of(BRUNO));

    mvc.perform(
            put(ACCOUNTS + "/" + BRUNO_ID + "/roles")
                .header(HttpHeaders.AUTHORIZATION, bearer("ADMIN"))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"roles\": [\"GUEST\"]}"))
        .andExpect(status().isBadRequest())
        .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON))
        .andExpect(jsonPath("$.title").value("Role not assignable"));

    verify(directory, never()).changeRoles(any(), any());
  }

  @Requirement("RIA-113")
  @Test
  void shouldAnswer400ForAnUnknownRoleName() throws Exception {
    mvc.perform(
            put(ACCOUNTS + "/" + BRUNO_ID + "/roles")
                .header(HttpHeaders.AUTHORIZATION, bearer("ADMIN"))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"roles\": [\"SUPERUSER\"]}"))
        .andExpect(status().isBadRequest());

    verifyNoInteractions(directory);
  }

  @Requirement("RIA-113")
  @Test
  void shouldAnswer400WhenTheRolesAreMissing() throws Exception {
    mvc.perform(
            put(ACCOUNTS + "/" + BRUNO_ID + "/roles")
                .header(HttpHeaders.AUTHORIZATION, bearer("ADMIN"))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{}"))
        .andExpect(status().isBadRequest());

    verifyNoInteractions(directory);
  }

  @Requirement("RIA-113")
  @Test
  void shouldAnswer409WhenTheAdminRemovesTheirOwnAdminRole() throws Exception {
    var admin =
        new Account(ADMIN_ID, "admin.riaride", "Ana Admin", null, true, EnumSet.of(Role.ADMIN));
    when(directory.find(ADMIN_ID)).thenReturn(Optional.of(admin));

    mvc.perform(
            put(ACCOUNTS + "/" + ADMIN_ID + "/roles")
                .header(HttpHeaders.AUTHORIZATION, bearer("ADMIN"))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"roles\": []}"))
        .andExpect(status().isConflict())
        .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON))
        .andExpect(jsonPath("$.title").value("Admin self-lockout"));

    verify(directory, never()).changeRoles(any(), any());
  }

  @Requirement("RIA-113")
  @Test
  void shouldAnswer404ForAnUnknownAccount() throws Exception {
    when(directory.find(BRUNO_ID)).thenReturn(Optional.empty());

    mvc.perform(
            put(ACCOUNTS + "/" + BRUNO_ID + "/roles")
                .header(HttpHeaders.AUTHORIZATION, bearer("ADMIN"))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"roles\": [\"TECHNICIAN\"]}"))
        .andExpect(status().isNotFound())
        .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON));
  }

  @Requirement("RIA-113")
  @Test
  void shouldDeactivateAnAccount() throws Exception {
    when(directory.find(BRUNO_ID)).thenReturn(Optional.of(BRUNO));

    mvc.perform(
            put(ACCOUNTS + "/" + BRUNO_ID + "/status")
                .header(HttpHeaders.AUTHORIZATION, bearer("ADMIN"))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"active\": false}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.active").value(false));

    verify(directory).setActive(BRUNO_ID, false);
  }

  @Requirement("RIA-113")
  @Test
  void shouldAnswer409WhenTheAdminDeactivatesThemself() throws Exception {
    mvc.perform(
            put(ACCOUNTS + "/" + ADMIN_ID + "/status")
                .header(HttpHeaders.AUTHORIZATION, bearer("ADMIN"))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"active\": false}"))
        .andExpect(status().isConflict());

    verify(directory, never()).setActive(any(), anyBoolean());
  }

  @Requirement("RIA-113")
  @Test
  void shouldAnswer400WhenTheStatusIsMissing() throws Exception {
    mvc.perform(
            put(ACCOUNTS + "/" + BRUNO_ID + "/status")
                .header(HttpHeaders.AUTHORIZATION, bearer("ADMIN"))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{}"))
        .andExpect(status().isBadRequest());

    verifyNoInteractions(directory);
  }

  @Requirement("RIA-113")
  @ParameterizedTest
  @ValueSource(strings = {"GUEST", "OPERATOR", "TECHNICIAN", "HOTEL_MANAGER"})
  void shouldRefuseEveryRoleButAdminWithoutAskingTheDirectory(String role) throws Exception {
    mvc.perform(get(ACCOUNTS).header(HttpHeaders.AUTHORIZATION, bearer(role)))
        .andExpect(status().isForbidden());
    mvc.perform(
            put(ACCOUNTS + "/" + BRUNO_ID + "/roles")
                .header(HttpHeaders.AUTHORIZATION, bearer(role))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"roles\": [\"ADMIN\"]}"))
        .andExpect(status().isForbidden());
    mvc.perform(
            put(ACCOUNTS + "/" + BRUNO_ID + "/status")
                .header(HttpHeaders.AUTHORIZATION, bearer(role))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"active\": false}"))
        .andExpect(status().isForbidden());

    verifyNoInteractions(directory);
  }

  @Requirement("RIA-113")
  @Test
  void shouldRequireAToken() throws Exception {
    mvc.perform(get(ACCOUNTS)).andExpect(status().isUnauthorized());

    verifyNoInteractions(directory);
  }

  @Requirement("RIA-113")
  @Test
  void shouldAnswer503WithoutKeycloakDetailsWhenTheIdentityProviderIsUnavailable()
      throws Exception {
    when(directory.search(any(), any(Integer.class), any(Integer.class)))
        .thenThrow(
            new IdentityProviderUnavailableException(
                "The Keycloak Admin API answered HTTP 403", null));

    var body =
        mvc.perform(get(ACCOUNTS).header(HttpHeaders.AUTHORIZATION, bearer("ADMIN")))
            .andExpect(status().isServiceUnavailable())
            .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON))
            .andReturn()
            .getResponse()
            .getContentAsString();

    // The trace id is random hex and can hold "403", so only that field is left out of the check.
    var document = JsonPath.parse(body);
    assertThat(document.read("$.traceId", String.class)).matches("[0-9a-f]{32}");
    String problem = document.delete("$.traceId").jsonString();
    assertThat(problem).doesNotContain("Keycloak").doesNotContain("403");
  }

  @Requirement("RIA-4181")
  @Test
  void shouldAnswer403WhenTheTokenBelongsToAnAdminWhoWasDemoted() throws Exception {
    when(directory.find(ADMIN_ID))
        .thenReturn(
            Optional.of(
                new Account(ADMIN_ID, "ana", "Ana", null, true, EnumSet.of(Role.OPERATOR))));

    mvc.perform(
            put(ACCOUNTS + "/" + BRUNO_ID + "/roles")
                .header(HttpHeaders.AUTHORIZATION, bearer("ADMIN"))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"roles\": [\"ADMIN\"]}"))
        .andExpect(status().isForbidden())
        .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON))
        .andExpect(jsonPath("$.title").value("Not an active admin"));
    mvc.perform(get(ACCOUNTS).header(HttpHeaders.AUTHORIZATION, bearer("ADMIN")))
        .andExpect(status().isForbidden());

    verify(directory, never()).changeRoles(any(), any());
  }

  @Requirement("RIA-4181")
  @Test
  void shouldAnswer403WhenTheTokenBelongsToAnAdminWhoWasDeactivated() throws Exception {
    when(directory.find(ADMIN_ID))
        .thenReturn(
            Optional.of(new Account(ADMIN_ID, "ana", "Ana", null, false, EnumSet.of(Role.ADMIN))));

    mvc.perform(
            put(ACCOUNTS + "/" + BRUNO_ID + "/status")
                .header(HttpHeaders.AUTHORIZATION, bearer("ADMIN"))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"active\": false}"))
        .andExpect(status().isForbidden());

    verify(directory, never()).setActive(any(), anyBoolean());
  }

  @Requirement("RIA-4183")
  @Test
  void shouldAnswer409WhenAGuestAccountIsGivenAStaffRole() throws Exception {
    var guest = new Account(BRUNO_ID, "guest.demo", "Guest", null, true, EnumSet.of(Role.GUEST));
    when(directory.find(BRUNO_ID)).thenReturn(Optional.of(guest));

    mvc.perform(
            put(ACCOUNTS + "/" + BRUNO_ID + "/roles")
                .header(HttpHeaders.AUTHORIZATION, bearer("ADMIN"))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"roles\": [\"OPERATOR\"]}"))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.title").value("Guest account"));

    verify(directory, never()).changeRoles(any(), any());
  }
}
