package com.riaride.accounts.internal.keycloak;

import org.springframework.boot.health.contributor.Health;
import org.springframework.boot.health.contributor.HealthIndicator;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

// The health component "keycloak" (RIA-175): UP while the realm answers through the address the
// backend uses for the Admin API, within the Admin API time-outs. It reads the realm's public
// endpoint, so it needs no token, and the details hold the realm and the failure's HTTP status or
// class names only, never a URL with a user id or a response body (QA Manual 3.4).
class KeycloakHealthIndicator implements HealthIndicator {

  private final RestClient client;
  private final KeycloakAdminProperties properties;

  KeycloakHealthIndicator(RestClient.Builder client, KeycloakAdminProperties properties) {
    this.client = client.baseUrl(properties.baseUrl()).build();
    this.properties = properties;
  }

  @Override
  public Health health() {
    try {
      client.get().uri("/realms/{realm}", properties.realm()).retrieve().toBodilessEntity();
      return Health.up().withDetail("realm", properties.realm()).build();
    } catch (RestClientException failure) {
      return Health.down()
          .withDetail("realm", properties.realm())
          .withDetail("error", KeycloakAdminClients.describe(failure))
          .build();
    }
  }
}
