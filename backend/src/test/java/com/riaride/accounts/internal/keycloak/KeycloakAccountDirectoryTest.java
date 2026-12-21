package com.riaride.accounts.internal.keycloak;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withNoContent;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withResourceNotFound;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.riaride.accounts.internal.application.Account;
import com.riaride.accounts.internal.application.AccountNotFoundException;
import com.riaride.accounts.internal.application.IdentityProviderUnavailableException;
import com.riaride.accounts.internal.domain.Role;
import com.riaride.accounts.internal.domain.RoleChange;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

// Unit test (Surefire): account administration through the Keycloak Admin API (RIA-113). Roles
// are the user's direct realm role mappings, the only ones that can be given or taken away here.
// A deactivated user is disabled and logged out. Any failure means the identity provider is
// unavailable (503), and its response is never carried in the exception.
class KeycloakAccountDirectoryTest {

  private static final String BASE = "http://keycloak.test";
  private static final String TOKEN = BASE + "/realms/riaride/protocol/openid-connect/token";
  private static final String ADMIN = BASE + "/admin/realms/riaride";
  private static final String USERS = ADMIN + "/users";
  private static final String ROLES = ADMIN + "/roles";

  private static final String BRUNO = "3f2b8c1e-5d4a-4e6f-9a7b-1c2d3e4f5a6b";
  private static final String BRUNO_JSON =
      "{\"id\": \""
          + BRUNO
          + "\", \"username\": \"bruno.costa\", \"firstName\": \"Bruno\","
          + " \"lastName\": \"Costa\", \"email\": \"bruno.costa@rodaleve.test\","
          + " \"enabled\": true}";

  private MockRestServiceServer keycloak;
  private KeycloakAccountDirectory directory;

  @BeforeEach
  void setUp() {
    var builder = RestClient.builder();
    keycloak = MockRestServiceServer.bindTo(builder).build();
    directory =
        new KeycloakAccountDirectory(
            builder, new KeycloakAdminProperties(BASE, "riaride", "riaride-backend", "secret"));
  }

  private void givenToken() {
    keycloak
        .expect(requestTo(TOKEN))
        .andExpect(method(HttpMethod.POST))
        .andRespond(withSuccess("{\"access_token\": \"token\"}", MediaType.APPLICATION_JSON));
  }

  private void givenDirectRealmRoles(String userId, String rolesJson) {
    keycloak
        .expect(requestTo(USERS + "/" + userId + "/role-mappings/realm"))
        .andExpect(method(HttpMethod.GET))
        .andRespond(withSuccess(rolesJson, MediaType.APPLICATION_JSON));
  }

  // Each listed user's own role mappings, never a role's member list: a role such as GUEST grows
  // with every stay, and a capped member list would show real guests with no role (review).
  @Requirement("RIA-113")
  @Test
  void shouldListTheMatchingUsersWithTheirPlatformRoles() {
    givenToken();
    keycloak
        .expect(requestTo(USERS + "?briefRepresentation=true&first=0&max=100"))
        .andExpect(method(HttpMethod.GET))
        .andExpect(header("Authorization", "Bearer token"))
        .andRespond(withSuccess("[" + BRUNO_JSON + "]", MediaType.APPLICATION_JSON));
    givenDirectRealmRoles(
        BRUNO,
        "[{\"name\": \"default-roles-riaride\"}, {\"name\": \"OPERATOR\"},"
            + " {\"name\": \"TECHNICIAN\"}]");

    var accounts = directory.search("bruno", 0, 50);

    assertThat(accounts).hasSize(1);
    var bruno = accounts.getFirst();
    assertThat(bruno.id()).isEqualTo(BRUNO);
    assertThat(bruno.username()).isEqualTo("bruno.costa");
    assertThat(bruno.name()).isEqualTo("Bruno Costa");
    assertThat(bruno.email()).isEqualTo("bruno.costa@rodaleve.test");
    assertThat(bruno.active()).isTrue();
    assertThat(bruno.roles()).containsExactlyInAnyOrder(Role.OPERATOR, Role.TECHNICIAN);
    keycloak.verify();
  }

  // RIA-4187: accents and case are ignored, and the text may be anywhere in the name or email.
  @Requirement("RIA-113")
  @ParameterizedTest
  @ValueSource(strings = {"simoes", "Simões", "rui", "example.test", "SIM"})
  void shouldMatchIgnoringAccentsAndInTheMiddleOfAWord(String search) {
    givenToken();
    var rui =
        "{\"id\": \""
            + BRUNO
            + "\", \"username\": \"rui.simoes\", \"firstName\": \"Rui\","
            + " \"lastName\": \"Simões\", \"email\": \"rui@example.test\", \"enabled\": true}";
    keycloak
        .expect(requestTo(USERS + "?briefRepresentation=true&first=0&max=100"))
        .andRespond(withSuccess("[" + rui + "," + BRUNO_JSON + "]", MediaType.APPLICATION_JSON));
    givenDirectRealmRoles(BRUNO, "[]");

    assertThat(directory.search(search, 0, 50))
        .extracting(Account::username)
        .containsExactly("rui.simoes");
    keycloak.verify();
  }

  @Requirement("RIA-113")
  @Test
  void shouldListEveryUserWhenTheSearchIsBlank() {
    givenToken();
    keycloak
        .expect(requestTo(USERS + "?briefRepresentation=true&first=0&max=20"))
        .andRespond(withSuccess("[]", MediaType.APPLICATION_JSON));

    assertThat(directory.search("  ", 0, 20)).isEmpty();
    keycloak.verify();
  }

  @Requirement("RIA-113")
  @Test
  void shouldStopScanningAfter1000Users() {
    givenToken();
    var page = "[" + String.join(",", java.util.Collections.nCopies(100, BRUNO_JSON)) + "]";
    for (int offset = 0; offset < 1000; offset += 100) {
      keycloak
          .expect(requestTo(USERS + "?briefRepresentation=true&first=" + offset + "&max=100"))
          .andRespond(withSuccess(page, MediaType.APPLICATION_JSON));
    }

    assertThat(directory.search("nobody", 0, 50)).isEmpty();
    keycloak.verify();
  }

  @Requirement("RIA-113")
  @Test
  void shouldFindAUserWithTheirDirectRealmRoles() {
    givenToken();
    keycloak
        .expect(requestTo(USERS + "/" + BRUNO))
        .andRespond(withSuccess(BRUNO_JSON, MediaType.APPLICATION_JSON));
    keycloak
        .expect(requestTo(USERS + "/" + BRUNO + "/role-mappings/realm"))
        .andRespond(
            withSuccess(
                "[{\"name\": \"default-roles-riaride\"}, {\"name\": \"OPERATOR\"}]",
                MediaType.APPLICATION_JSON));

    var bruno = directory.find(BRUNO);

    assertThat(bruno)
        .hasValueSatisfying(account -> assertThat(account.roles()).containsExactly(Role.OPERATOR));
    keycloak.verify();
  }

  @Requirement("RIA-113")
  @Test
  void shouldFindNothingForAnIdThatNamesNoUser() {
    givenToken();
    keycloak.expect(requestTo(USERS + "/" + BRUNO)).andRespond(withResourceNotFound());

    assertThat(directory.find(BRUNO)).isEmpty();
  }

  @Requirement("RIA-113")
  @Test
  void shouldFindNothingForAnIdThatIsNotAKeycloakId() {
    assertThat(directory.find("../roles")).isEmpty();
    assertThat(directory.find(null)).isEmpty();
    keycloak.verify();
  }

  @Requirement("RIA-113")
  @Test
  void shouldAddAndRemoveRealmRoleMappings() {
    givenToken();
    keycloak
        .expect(requestTo(ROLES + "/TECHNICIAN"))
        .andRespond(
            withSuccess(
                "{\"id\": \"role-tech\", \"name\": \"TECHNICIAN\"}", MediaType.APPLICATION_JSON));
    keycloak
        .expect(requestTo(USERS + "/" + BRUNO + "/role-mappings/realm"))
        .andExpect(method(HttpMethod.POST))
        .andExpect(content().json("[{\"id\": \"role-tech\", \"name\": \"TECHNICIAN\"}]"))
        .andRespond(withNoContent());
    keycloak
        .expect(requestTo(ROLES + "/OPERATOR"))
        .andRespond(
            withSuccess(
                "{\"id\": \"role-op\", \"name\": \"OPERATOR\"}", MediaType.APPLICATION_JSON));
    keycloak
        .expect(requestTo(USERS + "/" + BRUNO + "/role-mappings/realm"))
        .andExpect(method(HttpMethod.DELETE))
        .andExpect(content().json("[{\"id\": \"role-op\", \"name\": \"OPERATOR\"}]"))
        .andRespond(withNoContent());

    directory.changeRoles(BRUNO, new RoleChange(Set.of(Role.TECHNICIAN), Set.of(Role.OPERATOR)));

    keycloak.verify();
  }

  @Requirement("RIA-113")
  @Test
  void shouldDisableAndLogOutADeactivatedUser() {
    givenToken();
    keycloak
        .expect(requestTo(USERS + "/" + BRUNO))
        .andExpect(method(HttpMethod.PUT))
        .andExpect(content().json("{\"enabled\": false}"))
        .andRespond(withNoContent());
    keycloak
        .expect(requestTo(USERS + "/" + BRUNO + "/logout"))
        .andExpect(method(HttpMethod.POST))
        .andRespond(withNoContent());

    directory.setActive(BRUNO, false);

    keycloak.verify();
  }

  @Requirement("RIA-113")
  @Test
  void shouldEnableAReactivatedUserWithoutLoggingThemOut() {
    givenToken();
    keycloak
        .expect(requestTo(USERS + "/" + BRUNO))
        .andExpect(method(HttpMethod.PUT))
        .andExpect(content().json("{\"enabled\": true}"))
        .andRespond(withNoContent());

    directory.setActive(BRUNO, true);

    keycloak.verify();
  }

  @Requirement("RIA-113")
  @Test
  void shouldReportAnUnknownAccountWhenTheUserIsGoneBeforeTheChange() {
    givenToken();
    keycloak.expect(requestTo(USERS + "/" + BRUNO)).andRespond(withResourceNotFound());

    assertThatThrownBy(() -> directory.setActive(BRUNO, false))
        .isInstanceOf(AccountNotFoundException.class);
  }

  @Requirement("RIA-113")
  @Test
  void shouldReportUnavailableWithoutTheKeycloakResponse() {
    givenToken();
    keycloak
        .expect(requestTo(USERS + "/" + BRUNO))
        .andRespond(withServerError().body("secret detail"));

    assertThatThrownBy(() -> directory.find(BRUNO))
        .isInstanceOf(IdentityProviderUnavailableException.class)
        .hasNoCause()
        .hasMessageNotContaining("secret detail")
        .hasMessageContaining("500");
  }
}
