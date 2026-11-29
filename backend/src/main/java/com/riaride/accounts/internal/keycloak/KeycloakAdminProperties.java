package com.riaride.accounts.internal.keycloak;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.ConstructorBinding;
import org.springframework.boot.context.properties.bind.DefaultValue;

// The backend's service client for the Keycloak Admin API (ADR 0010).
// The secret comes from the environment, never from the repository. The timeouts bound every
// Admin API call, so a Keycloak that does not answer gives a 503 instead of holding a request
// thread (review of RIA-93): connectTimeout to open the connection, readTimeout to wait for the
// answer.
@ConfigurationProperties("riaride.keycloak.admin")
record KeycloakAdminProperties(
    String baseUrl,
    String realm,
    String clientId,
    String clientSecret,
    @DefaultValue("2s") Duration connectTimeout,
    @DefaultValue("5s") Duration readTimeout) {

  static final Duration DEFAULT_CONNECT_TIMEOUT = Duration.ofSeconds(2);
  static final Duration DEFAULT_READ_TIMEOUT = Duration.ofSeconds(5);

  @ConstructorBinding
  KeycloakAdminProperties {
    connectTimeout = connectTimeout == null ? DEFAULT_CONNECT_TIMEOUT : connectTimeout;
    readTimeout = readTimeout == null ? DEFAULT_READ_TIMEOUT : readTimeout;
  }

  // With the default timeouts.
  KeycloakAdminProperties(String baseUrl, String realm, String clientId, String clientSecret) {
    this(baseUrl, realm, clientId, clientSecret, DEFAULT_CONNECT_TIMEOUT, DEFAULT_READ_TIMEOUT);
  }

  @Override
  public String toString() {
    return "KeycloakAdminProperties[baseUrl="
        + baseUrl
        + ", realm="
        + realm
        + ", clientId="
        + clientId
        + ", clientSecret=********, connectTimeout="
        + connectTimeout
        + ", readTimeout="
        + readTimeout
        + "]";
  }
}
