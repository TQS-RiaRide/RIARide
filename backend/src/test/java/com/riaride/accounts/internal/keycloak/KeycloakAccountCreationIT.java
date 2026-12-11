package com.riaride.accounts.internal.keycloak;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.riaride.TestKeycloak;
import com.riaride.accounts.internal.application.EmailAlreadyRegisteredException;
import com.riaride.accounts.internal.application.NewStaffAccount;
import com.riaride.accounts.internal.domain.Role;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.keycloak.representations.idm.RoleRepresentation;
import org.springframework.web.client.RestClient;

// Integration test (Failsafe): account creation (RIA-1148) against a Keycloak container with the
// realm from infra/keycloak, through the backend's own service client, so it also proves that the
// client's realm-management roles are enough, and that it was given no more.
class KeycloakAccountCreationIT {

  private static final UUID PRAIA = UUID.fromString("00000000-0000-0000-0000-000000000002");

  private final String email = "ria1148-" + UUID.randomUUID() + "@example.test";
  private final String password = "Pw" + UUID.randomUUID();

  private KeycloakAccountDirectory directory;

  @BeforeEach
  void setUp() {
    directory =
        new KeycloakAccountDirectory(
            RestClient.builder(),
            new KeycloakAdminProperties(
                TestKeycloak.container().getAuthServerUrl(),
                TestKeycloak.REALM,
                TestKeycloak.BACKEND_CLIENT,
                TestKeycloak.backendClientSecret()));
  }

  @AfterEach
  void tearDown() {
    TestKeycloak.deleteUsersWithEmail(email);
  }

  private NewStaffAccount manager() {
    return new NewStaffAccount(email, "Lia", "Moura", Role.HOTEL_MANAGER, PRAIA, password);
  }

  @Requirement("RIA-1148")
  @Test
  void shouldCreateAnEnabledHotelManagerWithTheirHotelWhoMustChangeThePassword() {
    var account = directory.create(manager());

    var user = TestKeycloak.realm().users().get(account.id());
    var stored = user.toRepresentation();
    assertThat(stored.isEnabled()).isTrue();
    assertThat(stored.getEmail()).isEqualTo(email);
    assertThat(stored.getAttributes()).containsEntry("hotel_id", List.of(PRAIA.toString()));
    assertThat(stored.getRequiredActions()).containsExactly("UPDATE_PASSWORD");
    assertThat(user.roles().realmLevel().listAll())
        .extracting(RoleRepresentation::getName)
        .contains("HOTEL_MANAGER")
        .doesNotContain("OPERATOR", "TECHNICIAN", "ADMIN", "GUEST");
    assertThat(TestKeycloak.canLogIn(email, password)).isFalse();

    stored.setRequiredActions(List.of());
    user.update(stored);

    assertThat(TestKeycloak.canLogIn(email, password)).isTrue();
  }

  @Requirement("RIA-1148")
  @Test
  void shouldRefuseASecondAccountWithTheSameEmail() {
    directory.create(manager());
    var again =
        new NewStaffAccount(
            email.toUpperCase(Locale.ROOT), "Other", "Person", Role.OPERATOR, null, password);

    assertThatThrownBy(() -> directory.create(again))
        .isInstanceOf(EmailAlreadyRegisteredException.class);
    assertThat(TestKeycloak.usersWithEmail(email)).hasSize(1);
  }

  @Requirement("RIA-1148")
  @Test
  void shouldNeedNoMorePermissionsThanTheServiceClientHad() {
    var realm = TestKeycloak.realm();
    var backend = realm.clients().findByClientId(TestKeycloak.BACKEND_CLIENT).getFirst();
    var serviceAccount = realm.clients().get(backend.getId()).getServiceAccountUser();
    var management = realm.clients().findByClientId("realm-management").getFirst();

    var roles =
        realm.users().get(serviceAccount.getId()).roles().clientLevel(management.getId()).listAll();

    assertThat(roles)
        .extracting(RoleRepresentation::getName)
        .containsExactlyInAnyOrder("manage-users", "view-users", "view-realm");
  }
}
