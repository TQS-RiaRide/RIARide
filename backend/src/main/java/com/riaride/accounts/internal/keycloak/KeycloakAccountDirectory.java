package com.riaride.accounts.internal.keycloak;

import com.riaride.accounts.internal.application.Account;
import com.riaride.accounts.internal.application.AccountDirectory;
import com.riaride.accounts.internal.application.AccountNotFoundException;
import com.riaride.accounts.internal.application.IdentityProviderUnavailableException;
import com.riaride.accounts.internal.domain.Role;
import com.riaride.accounts.internal.domain.RoleChange;
import java.util.Collection;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;
import java.util.regex.Pattern;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpMethod;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

// Account administration through the Keycloak Admin API (RIA-113), with the backend's service
// client, whose manage-users role covers role mappings, enabling and logging out users. Roles are
// the user's direct realm role mappings: those are the ones that can be given or taken away here.
// A new token is requested for every operation, and nothing is cached.
class KeycloakAccountDirectory implements AccountDirectory {

  // Far more users per role than the group and RodaLeve will have.
  private static final int MAX_ROLE_USERS = 1000;

  // A Keycloak user id: a canonical lowercase UUID. The id goes into the request path, so anything
  // else never reaches Keycloak.
  private static final Pattern USER_ID =
      Pattern.compile("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}");

  private static final ParameterizedTypeReference<Map<String, Object>> OBJECT =
      new ParameterizedTypeReference<>() {};

  private static final ParameterizedTypeReference<List<Map<String, Object>>> LIST_OF_OBJECTS =
      new ParameterizedTypeReference<>() {};

  private final RestClient rest;
  private final KeycloakAdminProperties properties;

  KeycloakAccountDirectory(RestClient.Builder builder, KeycloakAdminProperties properties) {
    this.rest = builder.baseUrl(properties.baseUrl()).build();
    this.properties = properties;
  }

  // One call for the page of users and one per platform role for its users: far fewer calls than
  // reading the roles of each user.
  @Override
  public List<Account> search(String search, int first, int max) {
    return call(() -> {
      var token = token();
      var users = searchUsers(token, search, first, max);
      if (users.isEmpty()) {
        return List.of();
      }
      var rolesById = rolesByUserId(token);
      return users.stream()
          .map(user -> toAccount(user, rolesById.getOrDefault(idOf(user), Set.of())))
          .toList();
    });
  }

  @Override
  public Optional<Account> find(String id) {
    if (!isUserId(id)) {
      return Optional.empty();
    }
    return call(() -> {
      var token = token();
      try {
        var user = get(token, usersPath() + "/{id}", OBJECT, id);
        var roles = get(token, usersPath() + "/{id}/role-mappings/realm", LIST_OF_OBJECTS, id);
        return Optional.of(toAccount(user, Role.fromRealmRoles(namesOf(roles))));
      } catch (HttpClientErrorException.NotFound noSuchUser) {
        return Optional.empty();
      }
    });
  }

  @Override
  public void changeRoles(String id, RoleChange change) {
    requireUserId(id);
    call(() -> {
      var token = token();
      try {
        if (!change.toAdd().isEmpty()) {
          send(token, HttpMethod.POST, id, representations(token, change.toAdd()));
        }
        if (!change.toRemove().isEmpty()) {
          send(token, HttpMethod.DELETE, id, representations(token, change.toRemove()));
        }
      } catch (HttpClientErrorException.NotFound goneMeanwhile) {
        throw new AccountNotFoundException();
      }
      return null;
    });
  }

  // A disabled user can no longer get tokens; logging them out ends the sessions they still have,
  // so they cannot refresh their way back in.
  @Override
  public void setActive(String id, boolean active) {
    requireUserId(id);
    call(() -> {
      var token = token();
      try {
        rest.put()
            .uri(usersPath() + "/{id}", id)
            .headers(headers -> headers.setBearerAuth(token))
            .body(Map.of("enabled", active))
            .retrieve()
            .toBodilessEntity();
        if (!active) {
          rest.post()
              .uri(usersPath() + "/{id}/logout", id)
              .headers(headers -> headers.setBearerAuth(token))
              .retrieve()
              .toBodilessEntity();
        }
      } catch (HttpClientErrorException.NotFound goneMeanwhile) {
        throw new AccountNotFoundException();
      }
      return null;
    });
  }

  private List<Map<String, Object>> searchUsers(String token, String search, int first, int max) {
    var template = usersPath() + "?briefRepresentation=true&first={first}&max={max}";
    if (search == null || search.isBlank()) {
      return get(token, template, LIST_OF_OBJECTS, first, max);
    }
    return get(token, template + "&search={search}", LIST_OF_OBJECTS, first, max, search.strip());
  }

  private Map<String, Set<Role>> rolesByUserId(String token) {
    var rolesById = new HashMap<String, Set<Role>>();
    for (var role : Role.values()) {
      var users =
          get(
              token,
              rolesPath() + "/{role}/users?briefRepresentation=true&first=0&max={max}",
              LIST_OF_OBJECTS,
              role.name(),
              MAX_ROLE_USERS);
      users.forEach(user ->
          rolesById.computeIfAbsent(idOf(user), ignored -> EnumSet.noneOf(Role.class)).add(role));
    }
    return rolesById;
  }

  // The role representations Keycloak needs to add or remove a mapping: id and name.
  private List<Map<String, Object>> representations(String token, Set<Role> roles) {
    return roles.stream()
        .sorted()
        .map(role -> get(token, rolesPath() + "/{role}", OBJECT, role.name()))
        .map(role -> Map.of("id", role.get("id"), "name", role.get("name")))
        .toList();
  }

  private void send(String token, HttpMethod method, String id, List<Map<String, Object>> roles) {
    rest.method(method)
        .uri(usersPath() + "/{id}/role-mappings/realm", id)
        .headers(headers -> headers.setBearerAuth(token))
        .body(roles)
        .retrieve()
        .toBodilessEntity();
  }

  private <T> T get(
      String token, String template, ParameterizedTypeReference<T> type, Object... variables) {
    var body =
        rest.get()
            .uri(template, variables)
            .headers(headers -> headers.setBearerAuth(token))
            .retrieve()
            .body(type);
    if (body == null) {
      throw new IdentityProviderUnavailableException("Keycloak returned an empty body", null);
    }
    return body;
  }

  private String token() {
    return KeycloakAdminTokens.request(rest, properties)
        .orElseThrow(() ->
            new IdentityProviderUnavailableException("Keycloak returned no access token", null));
  }

  // No cause: the exception must not carry the Keycloak response (L4).
  private static <T> T call(Supplier<T> operation) {
    try {
      return operation.get();
    } catch (RestClientException failure) {
      throw new IdentityProviderUnavailableException(KeycloakAdminClients.describe(failure), null);
    }
  }

  private static Account toAccount(Map<String, Object> user, Set<Role> roles) {
    var email = text(user.get("email"));
    return new Account(
        idOf(user),
        text(user.get("username")),
        nameOf(user),
        email.isEmpty() ? null : email,
        Boolean.TRUE.equals(user.get("enabled")),
        roles);
  }

  // First and last name, either one alone, or else the username.
  private static String nameOf(Map<String, Object> user) {
    var name = (text(user.get("firstName")) + " " + text(user.get("lastName"))).strip();
    return name.isEmpty() ? text(user.get("username")) : name;
  }

  private static Collection<String> namesOf(List<Map<String, Object>> roles) {
    return roles.stream()
        .map(role -> role.get("name"))
        .filter(String.class::isInstance)
        .map(String.class::cast)
        .toList();
  }

  private static String idOf(Map<String, Object> user) {
    return String.valueOf(user.get("id"));
  }

  private static String text(Object value) {
    return value instanceof String string ? string.strip() : "";
  }

  private static boolean isUserId(String id) {
    return id != null && USER_ID.matcher(id).matches();
  }

  private static void requireUserId(String id) {
    if (!isUserId(id)) {
      throw new AccountNotFoundException();
    }
  }

  private String usersPath() {
    return "/admin/realms/" + properties.realm() + "/users";
  }

  private String rolesPath() {
    return "/admin/realms/" + properties.realm() + "/roles";
  }
}
