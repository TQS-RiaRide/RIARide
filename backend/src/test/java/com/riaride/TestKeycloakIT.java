package com.riaride;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

// Integration test (Failsafe) of the shared Keycloak test container itself.
class TestKeycloakIT {

  // With Keycloak's default of 60 seconds, a jump of the container's clock after the host slept
  // expired the admin token between its grant and its use (RIA-1152).
  @Test
  void shouldGiveTheAdminClientATokenThatOutlivesAClockJump() {
    try (var admin = TestKeycloak.container().getKeycloakAdminClient()) {
      var token = admin.tokenManager().getAccessToken();

      assertThat(token.getExpiresIn()).isEqualTo(TestKeycloak.ADMIN_TOKEN_LIFESPAN.toSeconds());
    }
  }
}
