package com.riaride.accounts.internal.keycloak;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withCreatedEntity;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withNoContent;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.riaride.accounts.internal.application.EmailAlreadyRegisteredException;
import com.riaride.accounts.internal.application.IdentityProviderUnavailableException;
import com.riaride.accounts.internal.application.IdentityRejectedException;
import com.riaride.accounts.internal.application.NewStaffAccount;
import com.riaride.accounts.internal.domain.Role;
import java.net.URI;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

// Unit test (Surefire): creating an account through the Keycloak Admin API (RIA-1148). The user is
// created disabled and enabled only once it has its role, and is deleted when a step fails, so no
// half-configured account can log in.
class KeycloakAccountCreationTest {

  private static final String BASE = "http://keycloak.test";
  private static final String TOKEN = BASE + "/realms/riaride/protocol/openid-connect/token";
  private static final String ADMIN = BASE + "/admin/realms/riaride";
  private static final String USERS = ADMIN + "/users";
  private static final String NEW_ID = "3f2b8c1e-5d4a-4e6f-9a7b-1c2d3e4f5a6b";
  private static final String NEW_USER = USERS + "/" + NEW_ID;
  private static final UUID PRAIA = UUID.fromString("00000000-0000-0000-0000-000000000002");
  private static final String PASSWORD = "Xk7pQ2mN9rT4vW6yZ8aB";

  private static final NewStaffAccount TECHNICIAN =
      new NewStaffAccount("nuno@rodaleve.test", "Nuno", "Faria", Role.TECHNICIAN, null, PASSWORD);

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
        .andRespond(withSuccess("{\"access_token\": \"token\"}", MediaType.APPLICATION_JSON));
  }

  private void givenTokenAndRole(String role) {
    givenToken();
    keycloak
        .expect(requestTo(ADMIN + "/roles/" + role))
        .andRespond(
            withSuccess(
                "{\"id\": \"role-id\", \"name\": \"" + role + "\"}", MediaType.APPLICATION_JSON));
  }

  private void givenUserCreated() {
    keycloak
        .expect(requestTo(USERS))
        .andExpect(method(HttpMethod.POST))
        .andRespond(withCreatedEntity(URI.create(NEW_USER)));
  }

  private void expectRoleMapping() {
    keycloak
        .expect(requestTo(NEW_USER + "/role-mappings/realm"))
        .andExpect(method(HttpMethod.POST))
        .andExpect(content().json("[{\"id\": \"role-id\", \"name\": \"TECHNICIAN\"}]"))
        .andRespond(withNoContent());
  }

  private void expectDelete() {
    keycloak
        .expect(requestTo(NEW_USER))
        .andExpect(method(HttpMethod.DELETE))
        .andRespond(withNoContent());
  }

  @Requirement("RIA-1148")
  @Test
  void shouldCreateTheUserDisabledThenGiveTheRoleThenEnableIt() {
    givenTokenAndRole("TECHNICIAN");
    keycloak
        .expect(requestTo(USERS))
        .andExpect(method(HttpMethod.POST))
        .andExpect(
            content()
                .json(
                    "{\"username\": \"nuno@rodaleve.test\", \"email\": \"nuno@rodaleve.test\","
                        + " \"firstName\": \"Nuno\", \"lastName\": \"Faria\", \"enabled\": false,"
                        + " \"emailVerified\": false,"
                        + " \"requiredActions\": [\"UPDATE_PASSWORD\"],"
                        + " \"credentials\": [{\"type\": \"password\", \"value\": \""
                        + PASSWORD
                        + "\", \"temporary\": true}]}",
                    JsonCompareMode.STRICT))
        .andRespond(withCreatedEntity(URI.create(NEW_USER)));
    expectRoleMapping();
    keycloak
        .expect(requestTo(NEW_USER))
        .andExpect(method(HttpMethod.PUT))
        .andExpect(content().json("{\"enabled\": true}", JsonCompareMode.STRICT))
        .andRespond(withNoContent());

    var account = directory.create(TECHNICIAN);

    keycloak.verify();
    assertThat(account.id()).isEqualTo(NEW_ID);
    assertThat(account.username()).isEqualTo("nuno@rodaleve.test");
    assertThat(account.name()).isEqualTo("Nuno Faria");
    assertThat(account.active()).isTrue();
    assertThat(account.roles()).containsExactly(Role.TECHNICIAN);
  }

  @Requirement("RIA-1148")
  @Test
  void shouldGiveAHotelManagerTheHotelAttribute() {
    givenTokenAndRole("HOTEL_MANAGER");
    keycloak
        .expect(requestTo(USERS))
        .andExpect(
            content()
                .json(
                    "{\"attributes\": {\"hotel_id\": [\"" + PRAIA + "\"]}}",
                    JsonCompareMode.LENIENT))
        .andRespond(withCreatedEntity(URI.create(NEW_USER)));
    keycloak.expect(requestTo(NEW_USER + "/role-mappings/realm")).andRespond(withNoContent());
    keycloak.expect(requestTo(NEW_USER)).andRespond(withNoContent());

    directory.create(
        new NewStaffAccount("lia@mares.test", "Lia", "Moura", Role.HOTEL_MANAGER, PRAIA, PASSWORD));

    keycloak.verify();
  }

  @Requirement("RIA-1148")
  @Test
  void shouldCreateNothingWhenTheRoleCannotBeRead() {
    givenToken();
    keycloak.expect(requestTo(ADMIN + "/roles/TECHNICIAN")).andRespond(withServerError());

    assertThatThrownBy(() -> directory.create(TECHNICIAN))
        .isInstanceOf(IdentityProviderUnavailableException.class);
    keycloak.verify();
  }

  @Requirement("RIA-1148")
  @Test
  void shouldRefuseAnEmailThatIsAlreadyRegisteredAndDeleteNothing() {
    givenTokenAndRole("TECHNICIAN");
    keycloak.expect(requestTo(USERS)).andRespond(withStatus(HttpStatus.CONFLICT));

    assertThatThrownBy(() -> directory.create(TECHNICIAN))
        .isInstanceOf(EmailAlreadyRegisteredException.class);
    keycloak.verify();
  }

  @Requirement("RIA-1148")
  @Test
  void shouldReportDetailsKeycloakRefusesWithoutItsResponse() {
    givenTokenAndRole("TECHNICIAN");
    keycloak
        .expect(requestTo(USERS))
        .andRespond(withStatus(HttpStatus.BAD_REQUEST).body("secret detail"));

    assertThatThrownBy(() -> directory.create(TECHNICIAN))
        .isInstanceOf(IdentityRejectedException.class)
        .hasNoCause();
  }

  @Requirement("RIA-1148")
  @Test
  void shouldDeleteTheUserWhenTheRoleCannotBeGiven() {
    givenTokenAndRole("TECHNICIAN");
    givenUserCreated();
    keycloak.expect(requestTo(NEW_USER + "/role-mappings/realm")).andRespond(withServerError());
    expectDelete();

    assertThatThrownBy(() -> directory.create(TECHNICIAN))
        .isInstanceOf(IdentityProviderUnavailableException.class)
        .hasMessageNotContaining(PASSWORD);
    keycloak.verify();
  }

  @Requirement("RIA-1148")
  @Test
  void shouldDeleteTheUserWhenItCannotBeEnabled() {
    givenTokenAndRole("TECHNICIAN");
    givenUserCreated();
    expectRoleMapping();
    keycloak
        .expect(requestTo(NEW_USER))
        .andExpect(method(HttpMethod.PUT))
        .andRespond(withServerError());
    expectDelete();

    assertThatThrownBy(() -> directory.create(TECHNICIAN))
        .isInstanceOf(IdentityProviderUnavailableException.class);
    keycloak.verify();
  }

  @Requirement("RIA-1148")
  @Test
  void shouldStillReportTheFailureWhenTheDeleteFailsToo() {
    givenTokenAndRole("TECHNICIAN");
    givenUserCreated();
    keycloak.expect(requestTo(NEW_USER + "/role-mappings/realm")).andRespond(withServerError());
    keycloak
        .expect(requestTo(NEW_USER))
        .andExpect(method(HttpMethod.DELETE))
        .andRespond(withServerError());

    assertThatThrownBy(() -> directory.create(TECHNICIAN))
        .isInstanceOf(IdentityProviderUnavailableException.class);
    keycloak.verify();
  }
}
