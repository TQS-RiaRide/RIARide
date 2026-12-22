package com.riaride.accounts.internal.keycloak;

import com.riaride.accounts.internal.application.Account;
import com.riaride.accounts.internal.application.AccountDirectory;
import com.riaride.accounts.internal.application.AccountNotFoundException;
import com.riaride.accounts.internal.application.EmailAlreadyRegisteredException;
import com.riaride.accounts.internal.application.IdentityProviderUnavailableException;
import com.riaride.accounts.internal.application.IdentityRejectedException;
import com.riaride.accounts.internal.application.NewStaffAccount;
import com.riaride.accounts.internal.domain.Role;
import com.riaride.accounts.internal.domain.RoleChange;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpMethod;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;

// Account administration through the Keycloak Admin API (RIA-113, RIA-1148), with the backend's
// service client, whose manage-users role covers creating and deleting users, role mappings,
// enabling and logging out users. Roles are
// the user's direct realm role mappings: those are the ones that can be given or taken away here.
// A new token is requested for every operation, and nothing is cached. Request bodies are never
// logged, so passwords do not reach the logs.
class KeycloakAccountDirectory implements AccountDirectory {

  // A Keycloak user id: a canonical lowercase UUID. The id goes into the request path, so anything
  // else never reaches Keycloak.
  private static final Pattern USER_ID =
      Pattern.compile("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}");

  private static final ParameterizedTypeReference<Map<String, Object>> OBJECT =
      new ParameterizedTypeReference<>() {};

  private static final ParameterizedTypeReference<List<Map<String, Object>>> LIST_OF_OBJECTS =
      new ParameterizedTypeReference<>() {};

  private static final int SCAN_PAGE = 100;
  private static final int SCAN_LIMIT = 1000;

  private static final Logger log = LoggerFactory.getLogger(KeycloakAccountDirectory.class);

  private final RestClient rest;
  private final KeycloakAdminProperties properties;

  KeycloakAccountDirectory(RestClient.Builder builder, KeycloakAdminProperties properties) {
    this.rest = builder.baseUrl(properties.baseUrl()).build();
    this.properties = properties;
  }

  // One call for the page of users, then one per user for their own role mappings. A role's
  // member list is never read: GUEST grows with every stay, and a capped list would show guests
  // with no role. The page is at most 100 users, so the calls stay bounded.
  @Override
  public List<Account> search(String search, int first, int max) {
    return call(() -> {
      var token = token();
      return searchUsers(token, search, first, max).stream()
          .map(user -> toAccount(user, directRoles(token, idOf(user))))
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
        return Optional.of(toAccount(user, directRoles(token, id)));
      } catch (HttpClientErrorException.NotFound noSuchUser) {
        return Optional.empty();
      }
    });
  }

  // A user cannot be created with realm roles, so it takes three calls. The user starts disabled
  // and is enabled only once it has its role, and is deleted when a step fails: whatever fails,
  // even the delete, no half-configured account can log in. The role is read first, so a failure
  // there creates nothing.
  @Override
  public Account create(NewStaffAccount account) {
    return call(() -> {
      var token = token();
      var role = representations(token, Set.of(account.role()));
      var id = createDisabled(token, account);
      try {
        send(token, HttpMethod.POST, id, role);
        setEnabled(token, id, true);
      } catch (RuntimeException failure) {
        deleteQuietly(token, id);
        throw failure;
      }
      return new Account(
          id,
          account.email(),
          account.firstName() + " " + account.lastName(),
          account.email(),
          true,
          Set.of(account.role()));
    });
  }

  private String createDisabled(String token, NewStaffAccount account) {
    try {
      var location =
          rest.post()
              .uri(usersPath())
              .headers(headers -> headers.setBearerAuth(token))
              .body(representationOf(account))
              .retrieve()
              .toBodilessEntity()
              .getHeaders()
              .getLocation();
      if (location == null) {
        throw new IdentityProviderUnavailableException(
            "Keycloak did not return the new user's location", null);
      }
      var path = location.getPath();
      return path.substring(path.lastIndexOf('/') + 1);
    } catch (HttpClientErrorException.Conflict taken) {
      throw new EmailAlreadyRegisteredException();
    } catch (HttpClientErrorException.BadRequest refused) {
      // No cause: the response can repeat what was sent.
      throw new IdentityRejectedException("Keycloak rejected the user (HTTP 400)", null);
    }
  }

  // Only these fields ever reach Keycloak: nothing the caller sends is copied as an attribute.
  private static Map<String, Object> representationOf(NewStaffAccount account) {
    var password =
        Map.of("type", "password", "value", account.temporaryPassword(), "temporary", true);
    var user = new HashMap<String, Object>();
    user.put("username", account.email());
    user.put("email", account.email());
    user.put("firstName", account.firstName());
    user.put("lastName", account.lastName());
    user.put("enabled", false);
    user.put("emailVerified", false);
    user.put("requiredActions", List.of("UPDATE_PASSWORD"));
    user.put("credentials", List.of(password));
    if (account.hotelId() != null) {
      user.put("attributes", Map.of("hotel_id", List.of(account.hotelId().toString())));
    }
    return user;
  }

  private void deleteQuietly(String token, String id) {
    try {
      rest.delete()
          .uri(usersPath() + "/{id}", id)
          .headers(headers -> headers.setBearerAuth(token))
          .retrieve()
          .toBodilessEntity();
    } catch (RuntimeException failure) {
      log.warn(
          "Could not delete the Keycloak user {} after a failed account creation ({})",
          id,
          failure.getClass().getSimpleName());
    }
  }

  private void setEnabled(String token, String id, boolean enabled) {
    rest.put()
        .uri(usersPath() + "/{id}", id)
        .headers(headers -> headers.setBearerAuth(token))
        .body(Map.of("enabled", enabled))
        .retrieve()
        .toBodilessEntity();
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
        setEnabled(token, id, active);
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

  // Keycloak's own search is accent-sensitive and, without a wildcard, matches only the start of a
  // word (RIA-4187). With a search text the users are read in pages of SCAN_PAGE, up to SCAN_LIMIT,
  // and matched here, ignoring case and accents, anywhere in the username, name or email.
  private List<Map<String, Object>> searchUsers(String token, String search, int first, int max) {
    var template = usersPath() + "?briefRepresentation=true&first={first}&max={max}";
    if (search == null || search.isBlank()) {
      return get(token, template, LIST_OF_OBJECTS, first, max);
    }
    var wanted = fold(search);
    var matches = new ArrayList<Map<String, Object>>();
    for (var offset = 0; offset < SCAN_LIMIT && matches.size() < first + max; offset += SCAN_PAGE) {
      var users = get(token, template, LIST_OF_OBJECTS, offset, SCAN_PAGE);
      users.stream().filter(user -> matches(user, wanted)).forEach(matches::add);
      if (users.size() < SCAN_PAGE) {
        break;
      }
    }
    return matches.stream().skip(first).limit(max).toList();
  }

  private static boolean matches(Map<String, Object> user, String wanted) {
    return fold(nameOf(user) + " " + text(user.get("username")) + " " + text(user.get("email")))
        .contains(wanted);
  }

  // Lower case with the accents removed: "Simões" becomes "simoes".
  private static String fold(String value) {
    return Normalizer.normalize(value.strip(), Normalizer.Form.NFD)
        .replaceAll("\\p{M}+", "")
        .toLowerCase(Locale.ROOT);
  }

  private Set<Role> directRoles(String token, String id) {
    return Role.fromRealmRoles(
        namesOf(get(token, usersPath() + "/{id}/role-mappings/realm", LIST_OF_OBJECTS, id)));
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
    } catch (AccountNotFoundException
        | EmailAlreadyRegisteredException
        | IdentityRejectedException
        | IdentityProviderUnavailableException domain) {
      throw domain;
    } catch (RuntimeException failure) {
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
