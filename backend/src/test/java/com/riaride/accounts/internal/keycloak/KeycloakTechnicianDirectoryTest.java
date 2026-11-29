package com.riaride.accounts.internal.keycloak;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.ExpectedCount.never;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.anything;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withResourceNotFound;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withUnauthorizedRequest;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.riaride.accounts.TechnicianDirectoryUnavailableException;
import java.io.IOException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

// Unit test (Surefire): the accounts module answers "is this user a technician?" (RIA-93) with
// two Keycloak Admin API calls: the user (404: no such user; enabled false: disabled, neither is a
// technician), then the user's effective realm roles (role-mappings/realm/composite), so a role
// given through a group or a composite role counts. Any other failure means the identity
// provider is unavailable (503). An id that is not a canonical lowercase UUID goes into no request
// path: it is not a technician, and Keycloak is never called.
class KeycloakTechnicianDirectoryTest {

  private static final String BASE = "http://keycloak.test";
  private static final String TOKEN = BASE + "/realms/riaride/protocol/openid-connect/token";
  private static final String USERS = BASE + "/admin/realms/riaride/users";

  // Keycloak user id of the RodaLeve technician Bruno Costa.
  private static final String BRUNO = "3f2b8c1e-5d4a-4e6f-9a7b-1c2d3e4f5a6b";

  private MockRestServiceServer keycloak;
  private KeycloakTechnicianDirectory directory;

  @BeforeEach
  void setUp() {
    var builder = RestClient.builder();
    keycloak = MockRestServiceServer.bindTo(builder).build();
    directory =
        new KeycloakTechnicianDirectory(
            builder, new KeycloakAdminProperties(BASE, "riaride", "riaride-backend", "secret"));
  }

  private void givenToken() {
    keycloak
        .expect(requestTo(TOKEN))
        .andExpect(method(HttpMethod.POST))
        .andRespond(withSuccess("{\"access_token\": \"token\"}", MediaType.APPLICATION_JSON));
  }

  private void givenUser(boolean enabled) {
    keycloak
        .expect(requestTo(USERS + "/" + BRUNO))
        .andExpect(method(HttpMethod.GET))
        .andExpect(header("Authorization", "Bearer token"))
        .andRespond(
            withSuccess(
                "{\"id\": \""
                    + BRUNO
                    + "\", \"username\": \"bruno.costa\", \"enabled\": "
                    + enabled
                    + "}",
                MediaType.APPLICATION_JSON));
  }

  private void givenEffectiveRealmRoles(String rolesJson) {
    keycloak
        .expect(requestTo(USERS + "/" + BRUNO + "/role-mappings/realm/composite"))
        .andExpect(method(HttpMethod.GET))
        .andExpect(header("Authorization", "Bearer token"))
        .andRespond(withSuccess(rolesJson, MediaType.APPLICATION_JSON));
  }

  @Requirement("RIA-93")
  @Test
  void shouldRecogniseAnEnabledUserWithTheTechnicianRole() {
    givenToken();
    givenUser(true);
    givenEffectiveRealmRoles("[{\"name\": \"default-roles-riaride\"}, {\"name\": \"TECHNICIAN\"}]");

    assertThat(directory.isTechnician(BRUNO)).isTrue();
    keycloak.verify();
  }

  // The effective roles include those of the user's groups and composite roles: Keycloak works
  // them out, so the adapter only has to read the composite mappings.
  @Requirement("RIA-93")
  @Test
  void shouldCountTheTechnicianRoleAmongTheEffectiveRoles() {
    givenToken();
    givenUser(true);
    givenEffectiveRealmRoles(
        "[{\"name\": \"offline_access\"}, {\"name\": \"SENIOR_TECHNICIAN\"},"
            + " {\"name\": \"TECHNICIAN\"}, {\"name\": \"uma_authorization\"}]");

    assertThat(directory.isTechnician(BRUNO)).isTrue();
  }

  @Requirement("RIA-93")
  @Test
  void shouldNotRecogniseAUserWithoutTheTechnicianRole() {
    givenToken();
    givenUser(true);
    givenEffectiveRealmRoles("[{\"name\": \"default-roles-riaride\"}, {\"name\": \"OPERATOR\"}]");

    assertThat(directory.isTechnician(BRUNO)).isFalse();
    keycloak.verify();
  }

  // Only the exact platform role counts (Role.fromRealmRoles): neither a role whose name contains
  // it nor the same name in lowercase.
  @Requirement("RIA-93")
  @Test
  void shouldNotRecogniseRolesThatOnlyLookLikeTheTechnicianRole() {
    givenToken();
    givenUser(true);
    givenEffectiveRealmRoles("[{\"name\": \"SENIOR_TECHNICIAN\"}, {\"name\": \"technician\"}]");

    assertThat(directory.isTechnician(BRUNO)).isFalse();
    keycloak.verify();
  }

  // Nothing is cached between checks: each one asks for its own token and reads the user and
  // their roles again, so a role removed in Keycloak counts at once.
  @Requirement("RIA-93")
  @Test
  void shouldAskKeycloakAgainOnEveryCheck() {
    givenToken();
    givenUser(true);
    givenEffectiveRealmRoles("[{\"name\": \"TECHNICIAN\"}]");
    givenToken();
    givenUser(true);
    givenEffectiveRealmRoles("[{\"name\": \"OPERATOR\"}]");

    assertThat(directory.isTechnician(BRUNO)).isTrue();
    assertThat(directory.isTechnician(BRUNO)).isFalse();
    keycloak.verify();
  }

  @Requirement("RIA-93")
  @Test
  void shouldNotRecogniseAUserWithNoRealmRoles() {
    givenToken();
    givenUser(true);
    givenEffectiveRealmRoles("[]");

    assertThat(directory.isTechnician(BRUNO)).isFalse();
  }

  // Product Owner, 29 November 2026: a disabled user could never sign in to see the ticket. The
  // roles are not read.
  @Requirement("RIA-93")
  @Test
  void shouldNotRecogniseADisabledUserWithTheTechnicianRole() {
    givenToken();
    givenUser(false);
    keycloak
        .expect(never(), requestTo(USERS + "/" + BRUNO + "/role-mappings/realm/composite"))
        .andRespond(withSuccess("[{\"name\": \"TECHNICIAN\"}]", MediaType.APPLICATION_JSON));

    assertThat(directory.isTechnician(BRUNO)).isFalse();
    keycloak.verify();
  }

  @Requirement("RIA-93")
  @Test
  void shouldNotRecogniseAnIdThatNamesNoUser() {
    givenToken();
    keycloak.expect(requestTo(USERS + "/" + BRUNO)).andRespond(withResourceNotFound());

    assertThat(directory.isTechnician(BRUNO)).isFalse();
    keycloak.verify();
  }

  @Requirement("RIA-93")
  @Test
  void shouldReportUnavailableWhenTheUserLookupFails() {
    givenToken();
    keycloak.expect(requestTo(USERS + "/" + BRUNO)).andRespond(withServerError());

    assertThatThrownBy(() -> directory.isTechnician(BRUNO))
        .isInstanceOf(TechnicianDirectoryUnavailableException.class);
  }

  // A 403 means the service account lacks view-users: a misconfiguration, not "not a technician".
  @Requirement("RIA-93")
  @Test
  void shouldReportUnavailableWhenTheServiceAccountMayNotReadTheUser() {
    givenToken();
    keycloak.expect(requestTo(USERS + "/" + BRUNO)).andRespond(withStatus(HttpStatus.FORBIDDEN));

    assertThatThrownBy(() -> directory.isTechnician(BRUNO))
        .isInstanceOf(TechnicianDirectoryUnavailableException.class);
  }

  @Requirement("RIA-93")
  @Test
  void shouldReportUnavailableWhenTheRoleLookupFails() {
    givenToken();
    givenUser(true);
    keycloak
        .expect(requestTo(USERS + "/" + BRUNO + "/role-mappings/realm/composite"))
        .andRespond(withServerError());

    assertThatThrownBy(() -> directory.isTechnician(BRUNO))
        .isInstanceOf(TechnicianDirectoryUnavailableException.class);
  }

  // A user deleted between the two calls: their roles answer 404, which is not an outage.
  @Requirement("RIA-93")
  @Test
  void shouldNotRecogniseAUserDeletedBeforeTheirRolesAreRead() {
    givenToken();
    givenUser(true);
    keycloak
        .expect(requestTo(USERS + "/" + BRUNO + "/role-mappings/realm/composite"))
        .andRespond(withResourceNotFound());

    assertThat(directory.isTechnician(BRUNO)).isFalse();
  }

  // For example unauthorized_client when the backend's service client is disabled.
  @Requirement("RIA-93")
  @Test
  void shouldReportUnavailableWhenKeycloakRefusesTheServiceClient() {
    keycloak.expect(requestTo(TOKEN)).andRespond(withUnauthorizedRequest());

    assertThatThrownBy(() -> directory.isTechnician(BRUNO))
        .isInstanceOf(TechnicianDirectoryUnavailableException.class);
  }

  @Requirement("RIA-93")
  @Test
  void shouldReportUnavailableWhenKeycloakGivesNoAccessToken() {
    keycloak
        .expect(requestTo(TOKEN))
        .andRespond(withSuccess("{\"error\": \"none\"}", MediaType.APPLICATION_JSON));

    assertThatThrownBy(() -> directory.isTechnician(BRUNO))
        .isInstanceOf(TechnicianDirectoryUnavailableException.class);
  }

  @Requirement("RIA-93")
  @Test
  void shouldReportUnavailableWhenKeycloakCannotBeReached() {
    keycloak.expect(requestTo(TOKEN)).andRespond(withException(new IOException("refused")));

    assertThatThrownBy(() -> directory.isTechnician(BRUNO))
        .isInstanceOf(TechnicianDirectoryUnavailableException.class);
  }

  // The id goes into the request path, so anything else than a canonical lowercase UUID (36
  // characters) is not a technician and never reaches Keycloak, not even for a token.
  @Requirement("RIA-93")
  @ParameterizedTest
  @NullAndEmptySource
  @ValueSource(
      strings = {
        "3F2B8C1E-5D4A-4E6F-9A7B-1C2D3E4F5A6B",
        "3f2b8c1e-5d4a-4e6f-9a7b-1c2d3e4f5a6",
        "3f2b8c1e-5d4a-4e6f-9a7b-1c2d3e4f5a6b0",
        "3f2b8c1e5d4a4e6f9a7b1c2d3e4f5a6b",
        "../../clients",
        "3f2b8c1e-5d4a-4e6f-9a7b-1c2d3e4f5a6b/role-mappings",
        "3f2b8c1e-5d4a-4e6f-9a7b-1c2d3e4f5a6b?briefRepresentation=true"
      })
  void shouldNotCallKeycloakForAnIdThatIsNotACanonicalLowercaseUuid(String userId) {
    keycloak.expect(never(), anything()).andRespond(withServerError());

    assertThat(directory.isTechnician(userId)).isFalse();
    keycloak.verify();
  }
}
