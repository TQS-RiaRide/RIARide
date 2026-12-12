package com.riaride.accounts.internal.keycloak;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.riaride.TestKeycloak;
import com.riaride.accounts.Technician;
import com.riaride.accounts.TechnicianDirectoryUnavailableException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.keycloak.admin.client.CreatedResponseUtil;
import org.keycloak.representations.idm.GroupRepresentation;
import org.keycloak.representations.idm.RoleRepresentation;
import org.keycloak.representations.idm.UserRepresentation;
import org.springframework.web.client.RestClient;

// Integration test (Failsafe): the technician check (RIA-93) against a Keycloak container with
// the realm from infra/keycloak, through the backend's own service client, so it also proves that
// view-users is enough to read a user and their effective realm roles. The technician role counts
// whether it is given to the user directly, through a group or through a composite role.
class KeycloakTechnicianDirectoryIT {

  private static final String TECHNICIAN = "TECHNICIAN";

  private final List<String> users = new ArrayList<>();
  private final List<String> groups = new ArrayList<>();
  private final List<String> roles = new ArrayList<>();

  private KeycloakTechnicianDirectory directory;

  @BeforeEach
  void setUp() {
    directory = directoryWith(TestKeycloak.container().getAuthServerUrl(), backendSecret());
  }

  @AfterEach
  void tearDown() {
    users.forEach(TestKeycloak::deleteUser);
    groups.forEach(id -> TestKeycloak.realm().groups().group(id).remove());
    roles.forEach(name -> TestKeycloak.realm().roles().deleteRole(name));
  }

  private static String backendSecret() {
    return TestKeycloak.backendClientSecret();
  }

  private static KeycloakTechnicianDirectory directoryWith(String baseUrl, String secret) {
    return new KeycloakTechnicianDirectory(
        RestClient.builder(),
        new KeycloakAdminProperties(
            baseUrl, TestKeycloak.REALM, TestKeycloak.BACKEND_CLIENT, secret));
  }

  // A RodaLeve user, enabled or not, with these realm roles given directly.
  private String user(String firstName, boolean enabled, String... realmRoles) {
    var user = new UserRepresentation();
    user.setUsername("ria93-" + UUID.randomUUID());
    user.setEmail(user.getUsername() + "@example.test");
    user.setFirstName(firstName);
    user.setLastName("RodaLeve");
    user.setEnabled(enabled);
    String id;
    try (var response = TestKeycloak.realm().users().create(user)) {
      id = CreatedResponseUtil.getCreatedId(response);
    }
    users.add(id);
    if (realmRoles.length > 0) {
      TestKeycloak.realm()
          .users()
          .get(id)
          .roles()
          .realmLevel()
          .add(List.of(realmRoles).stream().map(KeycloakTechnicianDirectoryIT::role).toList());
    }
    return id;
  }

  private static RoleRepresentation role(String name) {
    return TestKeycloak.realm().roles().get(name).toRepresentation();
  }

  @Requirement("RIA-93")
  @Test
  void shouldRecogniseAUserWithTheTechnicianRole() {
    var bruno = user("Bruno", true, TECHNICIAN);

    assertThat(directory.isTechnician(bruno)).isTrue();
  }

  @Requirement("RIA-93")
  @Test
  void shouldRecogniseAUserWhoIsATechnicianThroughAGroup() {
    var group = new GroupRepresentation();
    group.setName("ria93-workshop-" + UUID.randomUUID());
    String groupId;
    try (var response = TestKeycloak.realm().groups().add(group)) {
      groupId = CreatedResponseUtil.getCreatedId(response);
    }
    groups.add(groupId);
    TestKeycloak.realm()
        .groups()
        .group(groupId)
        .roles()
        .realmLevel()
        .add(List.of(role(TECHNICIAN)));
    var carla = user("Carla", true);
    TestKeycloak.realm().users().get(carla).joinGroup(groupId);

    assertThat(directory.isTechnician(carla)).isTrue();
  }

  @Requirement("RIA-93")
  @Test
  void shouldRecogniseAUserWhoIsATechnicianThroughACompositeRole() {
    var senior = new RoleRepresentation();
    senior.setName("RIA93_SENIOR_" + UUID.randomUUID().toString().substring(0, 8));
    TestKeycloak.realm().roles().create(senior);
    roles.add(senior.getName());
    TestKeycloak.realm().roles().get(senior.getName()).addComposites(List.of(role(TECHNICIAN)));
    var diogo = user("Diogo", true, senior.getName());

    assertThat(directory.isTechnician(diogo)).isTrue();
  }

  // Nothing is cached: a role removed by an admin counts at the next check.
  @Requirement("RIA-93")
  @Test
  void shouldNoLongerRecogniseATechnicianWhoseRoleWasRemoved() {
    var bruno = user("Bruno", true, TECHNICIAN);
    assertThat(directory.isTechnician(bruno)).isTrue();

    TestKeycloak.realm().users().get(bruno).roles().realmLevel().remove(List.of(role(TECHNICIAN)));

    assertThat(directory.isTechnician(bruno)).isFalse();
  }

  @Requirement("RIA-93")
  @Test
  void shouldNoLongerRecogniseATechnicianWhoseAccountWasDisabled() {
    var bruno = user("Bruno", true, TECHNICIAN);
    assertThat(directory.isTechnician(bruno)).isTrue();

    var account = TestKeycloak.realm().users().get(bruno);
    var representation = account.toRepresentation();
    representation.setEnabled(false);
    account.update(representation);

    assertThat(directory.isTechnician(bruno)).isFalse();
  }

  @Requirement("RIA-93")
  @Test
  void shouldNotRecogniseAnOperatorWithoutTheTechnicianRole() {
    var sofia = user("Sofia", true, "OPERATOR");

    assertThat(directory.isTechnician(sofia)).isFalse();
  }

  @Requirement("RIA-93")
  @Test
  void shouldNotRecogniseADisabledTechnician() {
    var hugo = user("Hugo", false, TECHNICIAN);

    assertThat(directory.isTechnician(hugo)).isFalse();
  }

  @Requirement("RIA-93")
  @Test
  void shouldNotRecogniseAnIdThatNamesNoUser() {
    assertThat(directory.isTechnician(UUID.randomUUID().toString())).isFalse();
  }

  // The same technician's id in uppercase is not their id: Keycloak is not asked.
  @Requirement("RIA-93")
  @Test
  void shouldNotRecogniseATechnicianIdInUppercase() {
    var bruno = user("Bruno", true, TECHNICIAN);

    assertThat(directory.isTechnician(bruno.toUpperCase(Locale.ROOT))).isFalse();
  }

  @Requirement("RIA-93")
  @Test
  void shouldReportUnavailableWhenTheServiceClientSecretIsWrong() {
    var bruno = user("Bruno", true, TECHNICIAN);
    var wrongSecret = directoryWith(TestKeycloak.container().getAuthServerUrl(), "not-the-secret");

    assertThatThrownBy(() -> wrongSecret.isTechnician(bruno))
        .isInstanceOf(TechnicianDirectoryUnavailableException.class);
  }

  // Port 1 is never a Keycloak: the connection is refused.
  @Requirement("RIA-93")
  @Test
  void shouldReportUnavailableWhenKeycloakCannotBeReached() {
    var unreachable = directoryWith("http://localhost:1", backendSecret());

    assertThatThrownBy(() -> unreachable.isTechnician(UUID.randomUUID().toString()))
        .isInstanceOf(TechnicianDirectoryUnavailableException.class);
  }

  // The list an operator picks from (RIA-93). The realm grants the backend's client view-realm,
  // which Keycloak requires to read a role's users and groups; other tests share the container,
  // so the list is checked for these users only.
  @Requirement("RIA-93")
  @Test
  void shouldListEnabledTechniciansGivenTheRoleDirectlyOrThroughAGroup() {
    final var bruno = user("Bruno", true, TECHNICIAN);
    var group = new GroupRepresentation();
    group.setName("ria93-workshop-" + UUID.randomUUID());
    String groupId;
    try (var response = TestKeycloak.realm().groups().add(group)) {
      groupId = CreatedResponseUtil.getCreatedId(response);
    }
    groups.add(groupId);
    TestKeycloak.realm()
        .groups()
        .group(groupId)
        .roles()
        .realmLevel()
        .add(List.of(role(TECHNICIAN)));
    var carla = user("Carla", true);
    TestKeycloak.realm().users().get(carla).joinGroup(groupId);
    var disabled = user("Elsa", false, TECHNICIAN);
    var operator = user("Sofia", true, "OPERATOR");

    var technicians = directory.technicians();

    assertThat(technicians)
        .contains(new Technician(bruno, "Bruno RodaLeve"), new Technician(carla, "Carla RodaLeve"));
    assertThat(technicians).extracting(Technician::id).doesNotContain(disabled, operator);
  }

  @Requirement("RIA-93")
  @Test
  void shouldReportUnavailableWhenTheTechniciansCannotBeListed() {
    var unreachable = directoryWith("http://localhost:1", backendSecret());

    assertThatThrownBy(unreachable::technicians)
        .isInstanceOf(TechnicianDirectoryUnavailableException.class);
  }
}
