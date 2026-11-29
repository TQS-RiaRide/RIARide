package com.riaride.accounts.internal.keycloak;

import com.riaride.accounts.TechnicianDirectory;
import com.riaride.accounts.TechnicianDirectoryUnavailableException;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

// Checks a technician against the Keycloak Admin API (RIA-93), with the backend's service client,
// whose view-users role is enough to read users and their roles. Two calls: the user, where a 404
// means no such user and enabled false a disabled one (neither is a technician), then the user's
// effective realm roles, which include those given through groups and composite roles. A new
// token is requested for every check and nothing is cached, so a role change counts at once.
class KeycloakTechnicianDirectory implements TechnicianDirectory {

  static final String TECHNICIAN_ROLE = "TECHNICIAN";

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
    } catch (RestClientResponseException failure) {
      // The exception is public API and goes to the logs, so the Keycloak failure is not its
      // cause: that message can hold the response body. Only the status is kept.
      throw new TechnicianDirectoryUnavailableException(
          "The Keycloak Admin API answered HTTP " + failure.getStatusCode().value(), null);
    } catch (RestClientException failure) {
      // Its message can hold the request URI, with the user id: only the class names are kept,
      // which tell a timeout from a refused connection.
      throw new TechnicianDirectoryUnavailableException(
          "The Keycloak Admin API could not be reached ("
              + failure.getClass().getSimpleName()
              + ", "
              + NestedExceptionUtils.getMostSpecificCause(failure).getClass().getSimpleName()
              + ")",
          null);
    }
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
