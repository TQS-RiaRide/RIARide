package com.riaride.accounts.internal.keycloak;

import java.util.Map;
import java.util.Optional;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.MediaType;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.web.client.RestClient;

// Gets an access token for the backend's service client (client credentials, ADR 0010). Every
// Admin API operation asks for a new one, so a client disabled or a secret rotated in Keycloak
// counts at once. HTTP failures are left to the caller, which maps them to its own exception.
final class KeycloakAdminTokens {

  private KeycloakAdminTokens() {}

  // Empty when Keycloak answers without an access token.
  static Optional<String> request(RestClient rest, KeycloakAdminProperties properties) {
    var form = new LinkedMultiValueMap<String, String>();
    form.add("grant_type", "client_credentials");
    form.add("client_id", properties.clientId());
    form.add("client_secret", properties.clientSecret());
    var response =
        rest.post()
            .uri("/realms/{realm}/protocol/openid-connect/token", properties.realm())
            .contentType(MediaType.APPLICATION_FORM_URLENCODED)
            .body(form)
            .retrieve()
            .body(new ParameterizedTypeReference<Map<String, Object>>() {});
    if (response == null || !(response.get("access_token") instanceof String token)) {
      return Optional.empty();
    }
    return Optional.of(token);
  }
}
