package com.riaride;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

// Integration test (Failsafe) of the shared Keycloak test container itself.
class TestKeycloakIT {

  private static final long TOKEN_AGE_TOLERANCE_SECONDS = 5;

  // With Keycloak's default of 60 seconds, a jump of the container's clock after the host slept
  // expired the admin token between its grant and its use (RIA-1152).
  @Test
  void shouldGiveTheAdminClientATokenThatOutlivesAClockJump() {
    try (var admin = TestKeycloak.container().getKeycloakAdminClient()) {
      var token = admin.tokenManager().getAccessToken();

      // The grant counts down from the lifespan, so a token issued a second ago has one less.
      var lifespan = TestKeycloak.ADMIN_TOKEN_LIFESPAN.toSeconds();
      assertThat(token.getExpiresIn()).isBetween(lifespan - TOKEN_AGE_TOLERANCE_SECONDS, lifespan);
    }
  }
}
