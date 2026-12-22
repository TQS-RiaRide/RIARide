package com.riaride.accounts.internal.keycloak;

import com.riaride.accounts.Technician;
import com.riaride.accounts.TechnicianDirectory;
import com.riaride.accounts.TechnicianDirectoryUnavailableException;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;

// Checks a technician against the Keycloak Admin API (RIA-93), with the backend's service client,
// whose view-users role is enough to read users and their roles. Two calls: the user, where a 404
// means no such user and enabled false a disabled one (neither is a technician), then the user's
// effective realm roles, which include those given through groups and composite roles. A new
// token is requested for every check and nothing is cached, so a role change counts at once.
class KeycloakTechnicianDirectory implements TechnicianDirectory {

  private static final Logger log = LoggerFactory.getLogger(KeycloakTechnicianDirectory.class);

  static final String TECHNICIAN_ROLE = "TECHNICIAN";

  // Page sizes of the list calls: far more technicians and groups than RodaLeve will have.
  private static final int MAX_USERS = 500;
  private static final int MAX_GROUPS = 100;
  private static final String PAGE = "?briefRepresentation=true&first=0&max={max}";

  // A Keycloak user id: a canonical lowercase UUID. The id goes into the request path, so anything
  // else (uppercase, a path, a query) never reaches Keycloak.
  private static final Pattern USER_ID =
      Pattern.compile("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}");

  private static final ParameterizedTypeReference<Map<String, Object>> OBJECT =
      new ParameterizedTypeReference<>() {};

  private static final ParameterizedTypeReference<List<Map<String, Object>>> LIST_OF_OBJECTS =
      new ParameterizedTypeReference<>() {};

  private final RestClient rest;
  private final KeycloakAdminProperties properties;

  KeycloakTechnicianDirectory(RestClient.Builder builder, KeycloakAdminProperties properties) {
    this.rest = builder.baseUrl(properties.baseUrl()).build();
    this.properties = properties;
  }

  @Override
  public boolean isTechnician(String userId) {
    if (userId == null || !USER_ID.matcher(userId).matches()) {
      return false;
    }
    try {
      var token =
          KeycloakAdminTokens.request(rest, properties)
              .orElseThrow(() ->
                  new TechnicianDirectoryUnavailableException(
                      "Keycloak returned no access token", null));
      var enabled = findUser(token, userId).map(user -> Boolean.TRUE.equals(user.get("enabled")));
      if (!enabled.orElse(false)) {
        return false;
      }
      return effectiveRealmRoles(token, userId).contains(TECHNICIAN_ROLE);
    } catch (TechnicianDirectoryUnavailableException unavailable) {
      throw unavailable;
    } catch (RuntimeException failure) {
      // Any failure talking to Keycloak, including a client bug seen while a timed-out read is
      // torn down. No cause: the public exception must not carry the Keycloak response (L4).
      throw new TechnicianDirectoryUnavailableException(
          KeycloakAdminClients.describe(failure), null);
    }
  }

  // The role's users, then the direct members of each group with the role. Keycloak lists neither
  // a composite role's users nor the members of a subgroup of such a group, though both pass
  // isTechnician; a full page may also have been cut, which is logged. Reading a role's users and
  // groups needs view-realm on the service client (infra/keycloak/riaride-realm.json); without it
  // Keycloak answers 403, reported as unavailable rather than as an empty list.
  @Override
  public List<Technician> technicians() {
    try {
      var token =
          KeycloakAdminTokens.request(rest, properties)
              .orElseThrow(() ->
                  new TechnicianDirectoryUnavailableException(
                      "Keycloak returned no access token", null));
      var byId = new LinkedHashMap<String, Map<String, Object>>();
      list(token, rolePath() + "/users" + PAGE, MAX_USERS)
          .forEach(user -> byId.putIfAbsent(String.valueOf(user.get("id")), user));
      for (var group : list(token, rolePath() + "/groups" + PAGE, MAX_GROUPS)) {
        // The group id comes from Keycloak, but still goes in as a template variable.
        list(token, groupsPath() + "/{group}/members" + PAGE, group.get("id"), MAX_USERS)
            .forEach(user -> byId.putIfAbsent(String.valueOf(user.get("id")), user));
      }
      return byId.values().stream()
          .filter(user -> Boolean.TRUE.equals(user.get("enabled")))
          .map(user -> new Technician(String.valueOf(user.get("id")), nameOf(user)))
          .sorted(
              Comparator.comparing(Technician::name, String.CASE_INSENSITIVE_ORDER)
                  .thenComparing(Technician::id))
          .toList();
    } catch (TechnicianDirectoryUnavailableException unavailable) {
      throw unavailable;
    } catch (RuntimeException failure) {
      // Any failure talking to Keycloak, including a client bug seen while a timed-out read is
      // torn down. No cause: the public exception must not carry the Keycloak response (L4).
      throw new TechnicianDirectoryUnavailableException(
          KeycloakAdminClients.describe(failure), null);
    }
  }

  private List<Map<String, Object>> list(String token, String template, Object... variables) {
    var items =
        rest.get()
            .uri(template, variables)
            .headers(headers -> headers.setBearerAuth(token))
            .retrieve()
            .body(LIST_OF_OBJECTS);
    if (items == null) {
      return List.of();
    }
    var page = (int) variables[variables.length - 1];
    if (items.size() >= page) {
      log.warn("The list of technicians may be incomplete: a page of {} came back full", page);
    }
    return items;
  }

  // First and last name, either one alone, or else the username.
  private static String nameOf(Map<String, Object> user) {
    var name = (text(user.get("firstName")) + " " + text(user.get("lastName"))).strip();
    return name.isEmpty() ? text(user.get("username")) : name;
  }

  private static String text(Object value) {
    return value instanceof String string ? string.strip() : "";
  }

  private String groupsPath() {
    return "/admin/realms/" + properties.realm() + "/groups";
  }

  private String rolePath() {
    return "/admin/realms/" + properties.realm() + "/roles/" + TECHNICIAN_ROLE;
  }

  // Empty for an id that names no user.
  private Optional<Map<String, Object>> findUser(String token, String userId) {
    try {
      var user =
          rest.get()
              .uri(usersPath() + "/{id}", userId)
              .headers(headers -> headers.setBearerAuth(token))
              .retrieve()
              .body(OBJECT);
      if (user == null) {
        throw new TechnicianDirectoryUnavailableException("Keycloak returned no user", null);
      }
      return Optional.of(user);
    } catch (HttpClientErrorException.NotFound noSuchUser) {
      return Optional.empty();
    }
  }

  // The names of the user's effective realm roles; none for a user deleted since it was read.
  private List<String> effectiveRealmRoles(String token, String userId) {
    try {
      var roles =
          rest.get()
              .uri(usersPath() + "/{id}/role-mappings/realm/composite", userId)
              .headers(headers -> headers.setBearerAuth(token))
              .retrieve()
              .body(LIST_OF_OBJECTS);
      return roles == null
          ? List.of()
          : roles.stream()
              .map(role -> role.get("name"))
              .filter(String.class::isInstance)
              .map(String.class::cast)
              .toList();
    } catch (HttpClientErrorException.NotFound deletedMeanwhile) {
      return List.of();
    }
  }

  private String usersPath() {
    return "/admin/realms/" + properties.realm() + "/users";
  }
}
