package com.riaride.accounts.internal.keycloak;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.fail;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.core.WireMockConfiguration;
import com.riaride.accounts.TechnicianDirectory;
import com.riaride.accounts.TechnicianDirectoryUnavailableException;
import com.riaride.accounts.internal.application.IdentityProviderUnavailableException;
import com.riaride.accounts.internal.application.NewGuestUser;
import java.time.Clock;
import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.web.client.RestClient;

// Unit test (Surefire): the Keycloak Admin API client gives up on a Keycloak that does not answer
// (review of RIA-93, M3), so an assignment or a guest sign-up fails with a 503 in bounded time
// instead of holding a request thread. The timeouts are riaride.keycloak.admin.connect-timeout
// and read-timeout (KeycloakAdminProperties.connectTimeout and readTimeout, Durations; defaults
// 2 s and 5 s). Keycloak is a local WireMock server that answers late; the properties are bound
// as Spring Boot binds them, with a read timeout of 200 ms. Each check must fail well before the
// server's delay of 3 s ends. The timeouts live in the builder that KeycloakAdminClients makes from
// the properties, and KeycloakConfiguration gives that builder to both adapters, which the last
// test checks on the configuration itself.
class KeycloakAdminTimeoutTest {

  private static final String PREFIX = "riaride.keycloak.admin";
  private static final String TOKEN = "/realms/riaride/protocol/openid-connect/token";
  private static final String BRUNO = "3f2b8c1e-5d4a-4e6f-9a7b-1c2d3e4f5a6b";
  private static final int LATE_MILLIS = 3000;
  private static final Duration BOUND = Duration.ofSeconds(2);

  private WireMockServer keycloak;

  @BeforeEach
  void startKeycloak() {
    keycloak = new WireMockServer(WireMockConfiguration.options().dynamicPort());
    keycloak.start();
  }

  @AfterEach
  void stopKeycloak() {
    keycloak.stop();
  }

  // The properties as Spring Boot binds riaride.keycloak.admin.*, plus these entries.
  private KeycloakAdminProperties properties(Map<String, String> extra) {
    var values = new HashMap<String, String>();
    values.put(PREFIX + ".base-url", keycloak.baseUrl());
    values.put(PREFIX + ".realm", "riaride");
    values.put(PREFIX + ".client-id", "riaride-backend");
    values.put(PREFIX + ".client-secret", "secret");
    values.putAll(extra);
    return new Binder(new MapConfigurationPropertySource(values))
        .bindOrCreate(PREFIX, KeycloakAdminProperties.class);
  }

  private KeycloakAdminProperties shortTimeouts() {
    return properties(
        Map.of(PREFIX + ".connect-timeout", "200ms", PREFIX + ".read-timeout", "200ms"));
  }

  private static Duration component(KeycloakAdminProperties properties, String name) {
    for (var component : KeycloakAdminProperties.class.getRecordComponents()) {
      if (component.getName().equals(name)) {
        assertThat(component.getType()).as(name).isEqualTo(Duration.class);
        try {
          var accessor = component.getAccessor();
          accessor.setAccessible(true);
          return (Duration) accessor.invoke(properties);
        } catch (ReflectiveOperationException failure) {
          throw new IllegalStateException(failure);
        }
      }
    }
    return fail("KeycloakAdminProperties has no component " + name);
  }

  // The adapters use the builder they are given; KeycloakAdminClients makes the one with the
  // timeouts (Product Owner, option b), so the adapters' MockRestServiceServer tests keep theirs.
  private static KeycloakTechnicianDirectory technicianDirectoryWith(
      KeycloakAdminProperties properties) {
    return new KeycloakTechnicianDirectory(KeycloakAdminClients.builder(properties), properties);
  }

  private void tokenAnswersAtOnce() {
    keycloak.stubFor(post(urlPathEqualTo(TOKEN)).willReturn(okJson("{\"access_token\": \"t\"}")));
  }

  private void tokenAnswersLate() {
    keycloak.stubFor(
        post(urlPathEqualTo(TOKEN))
            .willReturn(okJson("{\"access_token\": \"t\"}").withFixedDelay(LATE_MILLIS)));
  }

  @Requirement("RIA-93")
  @Test
  void shouldDefaultToAConnectTimeoutOf2SecondsAndAReadTimeoutOf5Seconds() {
    var defaults = properties(Map.of());

    assertThat(component(defaults, "connectTimeout")).isEqualTo(Duration.ofSeconds(2));
    assertThat(component(defaults, "readTimeout")).isEqualTo(Duration.ofSeconds(5));
  }

  @Requirement("RIA-93")
  @Test
  void shouldBindTheTimeoutsFromTheirProperties() {
    var configured =
        properties(Map.of(PREFIX + ".connect-timeout", "300ms", PREFIX + ".read-timeout", "200ms"));

    assertThat(component(configured, "connectTimeout")).isEqualTo(Duration.ofMillis(300));
    assertThat(component(configured, "readTimeout")).isEqualTo(Duration.ofMillis(200));
  }

  @Requirement("RIA-93")
  @Test
  void shouldGiveUpOnAUserLookupThatAnswersLaterThanTheReadTimeout() {
    tokenAnswersAtOnce();
    keycloak.stubFor(
        get(urlPathEqualTo("/admin/realms/riaride/users/" + BRUNO))
            .willReturn(
                aResponse()
                    .withHeader("Content-Type", "application/json")
                    .withBody("{\"id\": \"" + BRUNO + "\", \"enabled\": true}")
                    .withFixedDelay(LATE_MILLIS)));
    var directory = technicianDirectoryWith(shortTimeouts());

    assertTimeoutPreemptively(
        BOUND,
        () ->
            assertThatThrownBy(() -> directory.isTechnician(BRUNO))
                .isInstanceOf(TechnicianDirectoryUnavailableException.class));
  }

  @Requirement("RIA-93")
  @Test
  void shouldGiveUpOnATokenRequestThatAnswersLaterThanTheReadTimeout() {
    tokenAnswersLate();
    var directory = technicianDirectoryWith(shortTimeouts());

    assertTimeoutPreemptively(
        BOUND,
        () ->
            assertThatThrownBy(() -> directory.isTechnician(BRUNO))
                .isInstanceOf(TechnicianDirectoryUnavailableException.class));
  }

  // The JDK client can fail with a plain runtime exception while a timed-out read is torn down
  // (seen as "Inflater has been closed" in CI). Any such failure is still the Keycloak being
  // unavailable, so it must come out as TechnicianDirectoryUnavailableException, not as is.
  @Requirement("RIA-93")
  @Test
  void shouldReportAnUnexpectedClientFailureAsUnavailable() {
    RestClient.Builder failingClient =
        RestClient.builder()
            .requestFactory((uri, method) -> {
              throw new NullPointerException("Inflater has been closed");
            });
    var timeouts = shortTimeouts();
    var directory = new KeycloakTechnicianDirectory(failingClient, timeouts);
    var accounts = new KeycloakAccountDirectory(failingClient, timeouts);
    var identity = new KeycloakIdentityProvider(failingClient, timeouts, Clock.systemUTC());
    var health = new KeycloakHealthIndicator(failingClient, timeouts);
    var guest = new NewGuestUser("marta.sousa@example.test", "Salt-Pans-2026", "Marta", "Sousa");

    assertThatThrownBy(() -> directory.isTechnician(BRUNO))
        .isInstanceOf(TechnicianDirectoryUnavailableException.class);
    assertThatThrownBy(directory::technicians)
        .isInstanceOf(TechnicianDirectoryUnavailableException.class);
    assertThatThrownBy(() -> accounts.find(BRUNO))
        .isInstanceOf(IdentityProviderUnavailableException.class);
    assertThatThrownBy(() -> identity.createGuestUser(guest))
        .isInstanceOf(IdentityProviderUnavailableException.class);
    assertThatThrownBy(() -> identity.deleteUser(BRUNO))
        .isInstanceOf(IdentityProviderUnavailableException.class);
    assertThat(health.health().getStatus().getCode()).isEqualTo("DOWN");
  }

  @Requirement("RIA-93")
  @Test
  void shouldRethrowTechnicianDirectoryUnavailableExceptionAsIs() {
    var original = new TechnicianDirectoryUnavailableException("already mapped", null);
    RestClient.Builder failingClient =
        RestClient.builder()
            .requestFactory((uri, method) -> {
              throw original;
            });
    var directory = new KeycloakTechnicianDirectory(failingClient, shortTimeouts());

    assertThatThrownBy(() -> directory.isTechnician(BRUNO)).isSameAs(original);
    assertThatThrownBy(directory::technicians).isSameAs(original);
  }

  // Guest sign-up (RIA-51) shares the token request (KeycloakAdminTokens) and the properties.
  @Requirement("RIA-93")
  @Test
  void shouldGiveUpOnASignUpWhoseTokenRequestAnswersLaterThanTheReadTimeout() {
    tokenAnswersLate();
    var timeouts = shortTimeouts();
    var identity =
        new KeycloakIdentityProvider(
            KeycloakAdminClients.builder(timeouts), timeouts, Clock.systemUTC());
    var guest = new NewGuestUser("marta.sousa@example.test", "Salt-Pans-2026", "Marta", "Sousa");

    assertTimeoutPreemptively(
        BOUND,
        () ->
            assertThatThrownBy(() -> identity.createGuestUser(guest))
                .isInstanceOf(IdentityProviderUnavailableException.class));
  }

  // KeycloakConfiguration wires the builder with the timeouts into both adapters: with a read
  // timeout of 200 ms, the beans give up on a late Keycloak within the bound.
  @Requirement("RIA-93")
  @Test
  void shouldGiveTheConfiguredTimeoutsToBothAdapterBeans() {
    tokenAnswersLate();
    var guest = new NewGuestUser("marta.sousa@example.test", "Salt-Pans-2026", "Marta", "Sousa");

    new ApplicationContextRunner()
        .withUserConfiguration(KeycloakConfiguration.class)
        .withPropertyValues(
            PREFIX + ".base-url=" + keycloak.baseUrl(),
            PREFIX + ".realm=riaride",
            PREFIX + ".client-id=riaride-backend",
            PREFIX + ".client-secret=secret",
            PREFIX + ".connect-timeout=200ms",
            PREFIX + ".read-timeout=200ms")
        .run(context -> {
          var directory = context.getBean(TechnicianDirectory.class);
          var identity = context.getBean(KeycloakIdentityProvider.class);
          assertTimeoutPreemptively(
              BOUND,
              () ->
                  assertThatThrownBy(() -> directory.isTechnician(BRUNO))
                      .isInstanceOf(TechnicianDirectoryUnavailableException.class));
          assertTimeoutPreemptively(
              BOUND,
              () ->
                  assertThatThrownBy(() -> identity.createGuestUser(guest))
                      .isInstanceOf(IdentityProviderUnavailableException.class));
        });
  }
}
