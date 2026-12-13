package com.riaride.accounts.internal.keycloak;

import com.riaride.accounts.TechnicianDirectory;
import com.riaride.accounts.internal.application.AccountDirectory;
import java.time.Clock;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(KeycloakAdminProperties.class)
class KeycloakConfiguration {

  @Bean
  // The orphan-age check compares Keycloak's own creation timestamps, so it uses the real time,
  // not the business clock (which tests fix to another date).
  KeycloakIdentityProvider keycloakIdentityProvider(KeycloakAdminProperties properties) {
    return new KeycloakIdentityProvider(
        KeycloakAdminClients.builder(properties), properties, Clock.systemUTC());
  }

  // Other modules inject the interface only (RIA-93).
  @Bean
  TechnicianDirectory technicianDirectory(KeycloakAdminProperties properties) {
    return new KeycloakTechnicianDirectory(KeycloakAdminClients.builder(properties), properties);
  }

  // The health component "keycloak" (RIA-175).
  @Bean
  KeycloakHealthIndicator keycloakHealthIndicator(KeycloakAdminProperties properties) {
    return new KeycloakHealthIndicator(KeycloakAdminClients.builder(properties), properties);
  }

  // Account administration (RIA-113).
  @Bean
  AccountDirectory accountDirectory(KeycloakAdminProperties properties) {
    return new KeycloakAccountDirectory(KeycloakAdminClients.builder(properties), properties);
  }
}
