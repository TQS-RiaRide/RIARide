package com.riaride.accounts.internal.keycloak;

import java.net.http.HttpClient;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

// The HTTP client of the Keycloak Admin API adapters (ADR 0010). Every call is bounded by the
// connect and read timeouts of KeycloakAdminProperties, so a Keycloak that does not answer gives a
// 503 instead of holding a request thread (review of RIA-93). The adapters use the builder they
// are given, so their unit tests can bind a mock server to theirs.
final class KeycloakAdminClients {

  private KeycloakAdminClients() {}

  static RestClient.Builder builder(KeycloakAdminProperties properties) {
    var http = HttpClient.newBuilder().connectTimeout(properties.connectTimeout()).build();
    var requests = new JdkClientHttpRequestFactory(http);
    requests.setReadTimeout(properties.readTimeout());
    return RestClient.builder().requestFactory(requests);
  }

  // What went wrong, for an exception message that goes to the logs. The client's exception is
  // never kept as a cause: its message can hold the response body or the request URI, with a user
  // id. Only the HTTP status, or the class names that tell a timeout from a refused connection.
  static String describe(RestClientException failure) {
    if (failure instanceof RestClientResponseException response) {
      return "The Keycloak Admin API answered HTTP " + response.getStatusCode().value();
    }
    return "The Keycloak Admin API could not be reached ("
        + failure.getClass().getSimpleName()
        + ", "
        + NestedExceptionUtils.getMostSpecificCause(failure).getClass().getSimpleName()
        + ")";
  }
}
