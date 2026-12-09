package com.riaride.accounts.internal.keycloak;

import static org.assertj.core.api.Assertions.assertThat;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.riaride.TestKeycloak;
import com.riaride.accounts.internal.domain.Role;
import com.riaride.accounts.internal.domain.RoleChange;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.keycloak.admin.client.CreatedResponseUtil;
import org.keycloak.representations.idm.CredentialRepresentation;
import org.keycloak.representations.idm.RoleRepresentation;
import org.keycloak.representations.idm.UserRepresentation;
import org.springframework.web.client.RestClient;

// Integration test (Failsafe): account administration (RIA-113) against a Keycloak container with
// the realm from infra/keycloak, through the backend's own service client, so it also proves that
// the client's realm-management roles are enough to change role mappings and disable users.
class KeycloakAccountDirectoryIT {

  private static final String MARES_CENTRO = "00000000-0000-0000-0000-000000000001";

  private final List<String> users = new ArrayList<>();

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
    users.forEach(TestKeycloak::deleteUser);
  }

  @Requirement("RIA-113")
  @Test
  void shouldFindTheUserWithTheirDirectPlatformRoles() {
    var user = user("Bruno", "OPERATOR");

    var account = directory.find(user.id());

    assertThat(account)
        .hasValueSatisfying(found -> {
          assertThat(found.username()).isEqualTo(user.username());
          assertThat(found.name()).isEqualTo("Bruno RodaLeve");
          assertThat(found.active()).isTrue();
          assertThat(found.roles()).containsExactly(Role.OPERATOR);
        });
  }

  @Requirement("RIA-113")
  @Test
  void shouldListTheUsersThatMatchTheSearchWithTheirRoles() {
    var user = user("Carla", "TECHNICIAN");

    var accounts = directory.search(user.username(), 0, 10);

    assertThat(accounts)
        .singleElement()
        .satisfies(account -> {
          assertThat(account.id()).isEqualTo(user.id());
          assertThat(account.roles()).containsExactly(Role.TECHNICIAN);
        });
  }

  @Requirement("RIA-113")
  @Test
  void shouldGiveAndTakeAwayRealmRoles() {
    var user = user("Duarte", "OPERATOR");

    directory.changeRoles(
        user.id(), new RoleChange(Set.of(Role.TECHNICIAN), Set.of(Role.OPERATOR)));

    assertThat(realmRolesOf(user.id())).contains("TECHNICIAN").doesNotContain("OPERATOR");
  }

  @Requirement("RIA-113")
  @Test
  void shouldRefuseTheLoginOfADeactivatedUserUntilReactivated() {
    var user = user("Eva", "OPERATOR");
    assertThat(TestKeycloak.canLogIn(user.username(), user.password())).isTrue();

    directory.setActive(user.id(), false);

    assertThat(TestKeycloak.canLogIn(user.username(), user.password())).isFalse();
    assertThat(directory.find(user.id())).hasValueSatisfying(a -> assertThat(a.active()).isFalse());

    directory.setActive(user.id(), true);

    assertThat(TestKeycloak.canLogIn(user.username(), user.password())).isTrue();
  }

  // Disabling sends only "enabled": the user's names, email and hotel_id must survive it, or a
  // hotel manager would come back without their hotel (review of RIA-113).
  @Requirement("RIA-113")
  @Test
  void shouldKeepTheNamesEmailAndHotelOfADeactivatedAndReactivatedUser() {
    var user = user("Joana", "HOTEL_MANAGER");
    var resource = TestKeycloak.realm().users().get(user.id());
    var representation = resource.toRepresentation();
    representation.setAttributes(Map.of("hotel_id", List.of(MARES_CENTRO)));
    resource.update(representation);

    directory.setActive(user.id(), false);
    directory.setActive(user.id(), true);

    var after = resource.toRepresentation();
    assertThat(after.isEnabled()).isTrue();
    assertThat(after.getFirstName()).isEqualTo("Joana");
    assertThat(after.getLastName()).isEqualTo("RodaLeve");
    assertThat(after.getEmail()).isEqualTo(user.username() + "@example.test");
    assertThat(after.getAttributes()).containsEntry("hotel_id", List.of(MARES_CENTRO));
  }

  @Requirement("RIA-113")
  @Test
  void shouldFindNothingForAnIdThatNamesNoUser() {
    assertThat(directory.find(UUID.randomUUID().toString())).isEmpty();
  }

  private List<String> realmRolesOf(String id) {
    return TestKeycloak.realm().users().get(id).roles().realmLevel().listAll().stream()
        .map(RoleRepresentation::getName)
        .toList();
  }

  private record CreatedUser(String id, String username, String password) {}

  private CreatedUser user(String firstName, String role) {
    var username = "ria113-" + UUID.randomUUID();
    final var password = UUID.randomUUID().toString();
    var user = new UserRepresentation();
    user.setUsername(username);
    user.setEmail(username + "@example.test");
    user.setEmailVerified(true);
    user.setFirstName(firstName);
    user.setLastName("RodaLeve");
    user.setEnabled(true);
    var credential = new CredentialRepresentation();
    credential.setType(CredentialRepresentation.PASSWORD);
    credential.setValue(password);
    credential.setTemporary(false);
    user.setCredentials(List.of(credential));
    String id;
    try (var response = TestKeycloak.realm().users().create(user)) {
      id = CreatedResponseUtil.getCreatedId(response);
    }
    users.add(id);
    var realmRole = TestKeycloak.realm().roles().get(role).toRepresentation();
    TestKeycloak.realm().users().get(id).roles().realmLevel().add(List.of(realmRole));
    return new CreatedUser(id, username, password);
  }
}
