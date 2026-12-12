package com.riaride.accounts.internal.keycloak;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.riaride.accounts.Technician;
import com.riaride.accounts.TechnicianDirectoryUnavailableException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

// Unit test (Surefire): the technicians an operator can give a ticket to (RIA-93). The accounts
// module lists the enabled users with the TECHNICIAN realm role, given directly or through a
// group, with the Keycloak Admin API: the role's users, then the members of each group that has
// the role. A user in both appears once; the list is ordered by name. Any failure, including a
// service client without view-realm (403), means the identity provider is unavailable (503).
@ExtendWith(OutputCaptureExtension.class)
class KeycloakTechnicianListTest {

  private static final String BASE = "http://keycloak.test";
  private static final String TOKEN = BASE + "/realms/riaride/protocol/openid-connect/token";
  private static final String ADMIN = BASE + "/admin/realms/riaride";
  private static final String ROLE_USERS =
      ADMIN + "/roles/TECHNICIAN/users?briefRepresentation=true&first=0&max=500";
  private static final String ROLE_GROUPS =
      ADMIN + "/roles/TECHNICIAN/groups?briefRepresentation=true&first=0&max=100";
  private static final String WORKSHOP = "9d8c7b6a-5f4e-4d3c-8b2a-1f0e9d8c7b6a";
  private static final String WORKSHOP_MEMBERS =
      ADMIN + "/groups/" + WORKSHOP + "/members?briefRepresentation=true&first=0&max=500";

  // Keycloak user ids of the RodaLeve technicians.
  private static final String BRUNO = "3f2b8c1e-5d4a-4e6f-9a7b-1c2d3e4f5a6b";
  private static final String CARLA = "8a9b0c1d-2e3f-4a5b-8c6d-7e8f9a0b1c2d";
  private static final String DIOGO = "1a2b3c4d-5e6f-4a7b-8c9d-0e1f2a3b4c5d";
  private static final String ELSA = "6c7d8e9f-0a1b-4c2d-9e3f-4a5b6c7d8e9f";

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

  private void given(String url, String json) {
    keycloak
        .expect(requestTo(url))
        .andExpect(method(HttpMethod.GET))
        .andExpect(header("Authorization", "Bearer token"))
        .andRespond(withSuccess(json, MediaType.APPLICATION_JSON));
  }

  private static String user(String id, String username, String first, String last, boolean on) {
    return """
    {"id": "%s", "username": "%s", %s %s "enabled": %s}\
    """
        .formatted(
            id,
            username,
            first == null ? "" : "\"firstName\": \"" + first + "\",",
            last == null ? "" : "\"lastName\": \"" + last + "\",",
            on);
  }

  @Requirement("RIA-93")
  @Test
  void shouldListTechniciansGivenTheRoleDirectlyOrThroughAGroupOrderedByName() {
    givenToken();
    given(
        ROLE_USERS,
        "["
            + user(CARLA, "carla.dias", "Carla", "Dias", true)
            + ","
            + user(BRUNO, "bruno.costa", "Bruno", "Costa", true)
            + "]");
    given(ROLE_GROUPS, "[{\"id\": \"" + WORKSHOP + "\", \"name\": \"Workshop\"}]");
    given(WORKSHOP_MEMBERS, "[" + user(DIOGO, "diogo.neves", "Diogo", "Neves", true) + "]");

    assertThat(directory.technicians())
        .containsExactly(
            new Technician(BRUNO, "Bruno Costa"),
            new Technician(CARLA, "Carla Dias"),
            new Technician(DIOGO, "Diogo Neves"));
    keycloak.verify();
  }

  // A disabled account could never sign in to see the ticket (Product Owner, 29 November).
  @Requirement("RIA-93")
  @Test
  void shouldLeaveOutDisabledTechnicians() {
    givenToken();
    given(
        ROLE_USERS,
        "["
            + user(BRUNO, "bruno.costa", "Bruno", "Costa", true)
            + ","
            + user(ELSA, "elsa.ramos", "Elsa", "Ramos", false)
            + "]");
    given(ROLE_GROUPS, "[{\"id\": \"" + WORKSHOP + "\", \"name\": \"Workshop\"}]");
    given(WORKSHOP_MEMBERS, "[" + user(DIOGO, "diogo.neves", "Diogo", "Neves", false) + "]");

    assertThat(directory.technicians()).containsExactly(new Technician(BRUNO, "Bruno Costa"));
  }

  @Requirement("RIA-93")
  @Test
  void shouldListATechnicianWithTheRoleBothDirectlyAndThroughAGroupOnce() {
    givenToken();
    given(ROLE_USERS, "[" + user(BRUNO, "bruno.costa", "Bruno", "Costa", true) + "]");
    given(ROLE_GROUPS, "[{\"id\": \"" + WORKSHOP + "\", \"name\": \"Workshop\"}]");
    given(WORKSHOP_MEMBERS, "[" + user(BRUNO, "bruno.costa", "Bruno", "Costa", true) + "]");

    assertThat(directory.technicians()).containsExactly(new Technician(BRUNO, "Bruno Costa"));
  }

  // The name an operator sees: first and last name, either one alone, or the username.
  @Requirement("RIA-93")
  @Test
  void shouldNameATechnicianByTheirNamesOrElseTheirUsername() {
    givenToken();
    given(
        ROLE_USERS,
        "["
            + user(BRUNO, "bruno.costa", "Bruno", null, true)
            + ","
            + user(CARLA, "carla.dias", null, "Dias", true)
            + ","
            + user(DIOGO, "diogo.neves", null, null, true)
            + "]");
    given(ROLE_GROUPS, "[]");

    assertThat(directory.technicians())
        .containsExactly(
            new Technician(BRUNO, "Bruno"),
            new Technician(CARLA, "Dias"),
            new Technician(DIOGO, "diogo.neves"));
  }

  @Requirement("RIA-93")
  @Test
  void shouldListNoTechniciansWhenNobodyHasTheRole() {
    givenToken();
    given(ROLE_USERS, "[]");
    given(ROLE_GROUPS, "[]");

    assertThat(directory.technicians()).isEmpty();
  }

  // Without view-realm the service client cannot read a role's users: a misconfiguration that
  // must show as the identity provider being unavailable, not as an empty list.
  @Requirement("RIA-93")
  @Test
  void shouldReportUnavailableWhenKeycloakRefusesToListTheRolesUsers() {
    givenToken();
    keycloak
        .expect(requestTo(ROLE_USERS))
        .andRespond(withStatus(HttpStatus.FORBIDDEN).body("{\"error\": \"unknown_error\"}"));

    assertThatThrownBy(() -> directory.technicians())
        .isInstanceOf(TechnicianDirectoryUnavailableException.class)
        .hasMessageContaining("403")
        .hasMessageNotContaining("unknown_error")
        .hasNoCause();
  }

  @Requirement("RIA-93")
  @Test
  void shouldReportUnavailableWhenKeycloakGivesNoToken() {
    keycloak
        .expect(requestTo(TOKEN))
        .andRespond(withStatus(HttpStatus.UNAUTHORIZED).body("{\"error\": \"invalid_client\"}"));

    assertThatThrownBy(() -> directory.technicians())
        .isInstanceOf(TechnicianDirectoryUnavailableException.class)
        .hasMessageNotContaining("invalid_client")
        .hasNoCause();
  }

  // Keycloak returns at most a page (500 users, 100 groups): a full page may have been cut, which
  // the operator could not otherwise see, so it is logged.
  @Requirement("RIA-93")
  @Test
  void shouldWarnWhenTheListOfTheRolesUsersMayBeCut(CapturedOutput output) {
    givenToken();
    var users = new StringBuilder("[");
    for (var i = 0; i < 500; i++) {
      if (i > 0) {
        users.append(',');
      }
      var id = "00000000-0000-4000-8000-%012d".formatted(i);
      users.append(user(id, "tech" + i, "Tech", String.valueOf(i), true));
    }
    given(ROLE_USERS, users.append(']').toString());
    given(ROLE_GROUPS, "[]");

    assertThat(directory.technicians()).hasSize(500);
    assertThat(output.getAll()).contains("WARN").contains("500");
  }
}
