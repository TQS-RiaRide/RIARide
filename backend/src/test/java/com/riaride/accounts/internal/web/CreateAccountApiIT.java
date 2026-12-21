package com.riaride.accounts.internal.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.jayway.jsonpath.JsonPath;
import com.riaride.TestcontainersConfiguration;
import com.riaride.accounts.internal.application.Account;
import com.riaride.accounts.internal.application.AccountDirectory;
import com.riaride.accounts.internal.application.EmailAlreadyRegisteredException;
import com.riaride.accounts.internal.application.IdentityProviderUnavailableException;
import com.riaride.accounts.internal.application.IdentityRejectedException;
import com.riaride.accounts.internal.application.NewStaffAccount;
import com.riaride.accounts.internal.domain.Role;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

// Integration test (Failsafe): POST /api/v1/admin/accounts (RIA-1148) through the real security
// filter chain, controller, service and seeded hotels. Only the JwtDecoder and the
// AccountDirectory (tested against Keycloak in KeycloakAccountCreationIT) are replaced.
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@ExtendWith(OutputCaptureExtension.class)
class CreateAccountApiIT {

  private static final String ACCOUNTS = "/api/v1/admin/accounts";
  private static final String PROBLEM_JSON = "application/problem+json";
  private static final String PRAIA = "00000000-0000-0000-0000-000000000002";
  private static final String NEW_ID = "3f2b8c1e-5d4a-4e6f-9a7b-1c2d3e4f5a6b";
  private static final String TECHNICIAN_BODY =
      "{\"firstName\": \"Nuno\", \"lastName\": \"Faria\","
          + " \"email\": \"nuno@rodaleve.test\", \"role\": \"TECHNICIAN\"}";

  @Autowired private MockMvc mvc;

  @MockitoBean private JwtDecoder jwtDecoder;

  @MockitoBean private AccountDirectory directory;

  @BeforeEach
  void tokens() {
    when(directory.find(any()))
        .thenReturn(
            Optional.of(new Account(NEW_ID, "ana", "Ana Admin", null, true, Set.of(Role.ADMIN))));
    for (var role : List.of("GUEST", "OPERATOR", "ADMIN", "HOTEL_MANAGER", "TECHNICIAN")) {
      when(jwtDecoder.decode(role))
          .thenReturn(
              Jwt.withTokenValue(role)
                  .header("alg", "RS256")
                  .subject(UUID.randomUUID().toString())
                  .issuedAt(Instant.now())
                  .expiresAt(Instant.now().plusSeconds(300))
                  .claim("realm_access", Map.of("roles", List.of(role)))
                  .build());
    }
  }

  private ResultActions create(String role, String body) throws Exception {
    return mvc.perform(
        post(ACCOUNTS)
            .header(HttpHeaders.AUTHORIZATION, "Bearer " + role)
            .contentType(MediaType.APPLICATION_JSON)
            .content(body));
  }

  private void givenCreated(Role role) {
    var email = "nuno@rodaleve.test";
    when(directory.create(any()))
        .thenReturn(new Account(NEW_ID, email, "Nuno Faria", email, true, Set.of(role)));
  }

  private NewStaffAccount sent() {
    var sent = ArgumentCaptor.forClass(NewStaffAccount.class);
    verify(directory).create(sent.capture());
    return sent.getValue();
  }

  @Requirement("RIA-1148")
  @Test
  void shouldAnswerOnceWithTheTemporaryPasswordAndNeverLogIt(CapturedOutput output)
      throws Exception {
    givenCreated(Role.TECHNICIAN);

    var result =
        create("ADMIN", TECHNICIAN_BODY)
            .andExpect(status().isCreated())
            .andExpect(header().string(HttpHeaders.CACHE_CONTROL, containsString("no-store")))
            .andExpect(jsonPath("$.account.id").value(NEW_ID))
            .andExpect(jsonPath("$.account.roles[0]").value("TECHNICIAN"));

    var password = sent().temporaryPassword();
    result.andExpect(jsonPath("$.temporaryPassword").value(password));
    assertThat(output.getAll()).doesNotContain(password);
  }

  @Requirement("RIA-1148")
  @Test
  void shouldCreateAHotelManagerOfASeededHotel() throws Exception {
    givenCreated(Role.HOTEL_MANAGER);

    create(
            "ADMIN",
            "{\"firstName\": \"Lia\", \"lastName\": \"Moura\", \"email\": \"lia@mares.test\","
                + " \"role\": \"HOTEL_MANAGER\", \"hotelId\": \""
                + PRAIA
                + "\"}")
        .andExpect(status().isCreated());

    assertThat(sent().hotelId()).hasToString(PRAIA);
  }

  @Requirement("RIA-1148")
  @Test
  void shouldIgnoreEveryFieldThatIsNotPartOfTheRequest() throws Exception {
    givenCreated(Role.TECHNICIAN);

    create(
            "ADMIN",
            "{\"firstName\": \"Nuno\", \"lastName\": \"Faria\","
                + " \"email\": \"nuno@rodaleve.test\", \"role\": \"TECHNICIAN\","
                + " \"temporaryPassword\": \"chosen-by-caller\","
                + " \"attributes\": {\"hotel_id\": [\""
                + PRAIA
                + "\"]}, \"realmRoles\": [\"ADMIN\"], \"enabled\": false,"
                + " \"username\": \"admin.riaride\"}")
        .andExpect(status().isCreated());

    var account = sent();
    assertThat(account.role()).isEqualTo(Role.TECHNICIAN);
    assertThat(account.hotelId()).isNull();
    assertThat(account.email()).isEqualTo("nuno@rodaleve.test");
    assertThat(account.temporaryPassword()).isNotEqualTo("chosen-by-caller");
  }

  @Requirement("RIA-1148")
  @ParameterizedTest
  @ValueSource(strings = {"ADMIN", "GUEST", "SUPERUSER", "manage-users"})
  void shouldAnswer400ForARoleOutsideTheAllowlist(String role) throws Exception {
    create("ADMIN", TECHNICIAN_BODY.replace("TECHNICIAN", role))
        .andExpect(status().isBadRequest())
        .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON));

    verify(directory, never()).create(any());
  }

  @Requirement("RIA-1148")
  @ParameterizedTest
  @ValueSource(
      strings = {
        "\"role\": \"HOTEL_MANAGER\"",
        "\"role\": \"HOTEL_MANAGER\", \"hotelId\": \"00000000-0000-0000-0000-0000000000ff\"",
        "\"role\": \"OPERATOR\", \"hotelId\": \"" + PRAIA + "\""
      })
  void shouldAnswer400ForAHotelThatDoesNotFitTheRole(String roleAndHotel) throws Exception {
    create("ADMIN", TECHNICIAN_BODY.replace("\"role\": \"TECHNICIAN\"", roleAndHotel))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.title").value("Hotel not valid"));

    verify(directory, never()).create(any());
  }

  @Requirement("RIA-1148")
  @ParameterizedTest
  @ValueSource(
      strings = {
        "{}",
        "{\"firstName\": \" \", \"lastName\": \"F\", \"email\": \"a@b.test\","
            + " \"role\": \"OPERATOR\"}",
        "{\"firstName\": \"N\", \"lastName\": \"\", \"email\": \"a@b.test\","
            + " \"role\": \"OPERATOR\"}",
        "{\"firstName\": \"N\", \"lastName\": \"F\", \"email\": \"not-an-email\","
            + " \"role\": \"OPERATOR\"}",
        "{\"firstName\": \"N\", \"lastName\": \"F\", \"email\": \"a@b.test\"}",
        "{\"firstName\": \"N\", \"lastName\": \"F\", \"email\": \"a@b.test\","
            + " \"role\": \"HOTEL_MANAGER\", \"hotelId\": \"praia\"}"
      })
  void shouldAnswer400ForInvalidDetails(String body) throws Exception {
    create("ADMIN", body)
        .andExpect(status().isBadRequest())
        .andExpect(content().contentTypeCompatibleWith(PROBLEM_JSON));

    verifyNoInteractions(directory);
  }

  @Requirement("RIA-1148")
  @Test
  void shouldAnswer409ForAnEmailThatIsAlreadyRegistered() throws Exception {
    when(directory.create(any())).thenThrow(new EmailAlreadyRegisteredException());

    create("ADMIN", TECHNICIAN_BODY)
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.title").value("Email already registered"));
  }

  @Requirement("RIA-1148")
  @Test
  void shouldAnswer422WhenTheIdentityProviderRefusesTheDetails() throws Exception {
    when(directory.create(any()))
        .thenThrow(new IdentityRejectedException("Keycloak rejected the user (HTTP 400)", null));

    create("ADMIN", TECHNICIAN_BODY)
        .andExpect(status().isUnprocessableContent())
        .andExpect(jsonPath("$.title").value("Account details rejected"));
  }

  @Requirement("RIA-1148")
  @Test
  void shouldAnswer503WithoutKeycloakDetails() throws Exception {
    when(directory.create(any()))
        .thenThrow(
            new IdentityProviderUnavailableException(
                "The Keycloak Admin API answered HTTP 403", null));

    var body =
        create("ADMIN", TECHNICIAN_BODY)
            .andExpect(status().isServiceUnavailable())
            .andReturn()
            .getResponse()
            .getContentAsString();

    // The trace id is random hex and can hold "403", so only that field is left out of the check.
    var document = JsonPath.parse(body);
    assertThat(document.read("$.traceId", String.class)).matches("[0-9a-f]{32}");
    String problem = document.delete("$.traceId").jsonString();
    assertThat(problem).doesNotContain("Keycloak").doesNotContain("403");
  }

  @Requirement("RIA-1148")
  @ParameterizedTest
  @ValueSource(strings = {"GUEST", "OPERATOR", "TECHNICIAN", "HOTEL_MANAGER"})
  void shouldRefuseEveryRoleButAdmin(String role) throws Exception {
    create(role, TECHNICIAN_BODY).andExpect(status().isForbidden());

    verifyNoInteractions(directory);
  }

  @Requirement("RIA-1148")
  @Test
  void shouldRequireAToken() throws Exception {
    mvc.perform(post(ACCOUNTS).contentType(MediaType.APPLICATION_JSON).content(TECHNICIAN_BODY))
        .andExpect(status().isUnauthorized());

    verifyNoInteractions(directory);
  }
}
