package com.riaride.accounts.internal.keycloak;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.health.contributor.Status;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

// Unit test (Surefire): the health component "keycloak" (RIA-175), which reads the realm's public
// endpoint through the Admin API's address.
class KeycloakHealthIndicatorTest {

  private static final String BASE = "http://keycloak.test";

  private MockRestServiceServer keycloak;
  private KeycloakHealthIndicator indicator;

  @BeforeEach
  void setUp() {
    var builder = RestClient.builder();
    keycloak = MockRestServiceServer.bindTo(builder).build();
    indicator =
        new KeycloakHealthIndicator(
            builder, new KeycloakAdminProperties(BASE, "riaride", "riaride-backend", "secret"));
  }

  @Requirement("RIA-175")
  @Test
  void shouldBeUpWhileTheRealmAnswers() {
    keycloak
        .expect(requestTo(BASE + "/realms/riaride"))
        .andRespond(withSuccess("{\"realm\":\"riaride\"}", MediaType.APPLICATION_JSON));

    var health = indicator.health();

    assertThat(health.getStatus()).isEqualTo(Status.UP);
    assertThat(health.getDetails()).containsEntry("realm", "riaride");
  }

  @Requirement("RIA-175")
  @Test
  void shouldBeDownWithTheHttpStatusOnly() {
    keycloak
        .expect(requestTo(BASE + "/realms/riaride"))
        .andRespond(withServerError().body("internal details"));

    var health = indicator.health();

    assertThat(health.getStatus()).isEqualTo(Status.DOWN);
    assertThat(health.getDetails().get("error")).asString().contains("HTTP 500");
    assertThat(health.getDetails().toString()).doesNotContain("internal details", "secret");
  }
}
