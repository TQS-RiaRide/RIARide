package com.riaride.security;

import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static io.restassured.RestAssured.given;
import static org.assertj.core.api.Assertions.assertThat;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.github.tomakehurst.wiremock.WireMockServer;
import com.github.tomakehurst.wiremock.core.WireMockConfiguration;
import com.nimbusds.jose.JOSEObjectType;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.riaride.TestcontainersConfiguration;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

// Integration test (Failsafe): an expired JWT signed by the configured issuer's real key is
// rejected with 401 and problem details (RIA-86). Uses WireMock for OIDC discovery/JWKS so the
// real NimbusJwtDecoder and JwtTimestampValidator run without waiting past Spring Security's
// default 60-second clock skew.
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
@Import(TestcontainersConfiguration.class)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class ExpiredTokenIT {

  private static final String PROBLEM_JSON = "application/problem+json";
  private static final String REALM_PATH = "/realms/riaride";
  private static final String JWKS_PATH = REALM_PATH + "/protocol/openid-connect/certs";
  private static final String DISCOVERY_PATH = REALM_PATH + "/.well-known/openid-configuration";

  private static final WireMockServer ISSUER =
      new WireMockServer(WireMockConfiguration.options().dynamicPort());
  private static final RSAKey RSA_KEY = generateKey();

  @LocalServerPort private int port;

  @DynamicPropertySource
  static void issuerProperties(DynamicPropertyRegistry registry) {
    if (!ISSUER.isRunning()) {
      ISSUER.start();
    }
    var issuerUrl = ISSUER.baseUrl() + REALM_PATH;
    var jwksUrl = ISSUER.baseUrl() + JWKS_PATH;
    ISSUER.stubFor(
        get(urlEqualTo(DISCOVERY_PATH))
            .willReturn(
                okJson(
                    """
                    {
                      "issuer": "%s",
                      "jwks_uri": "%s"
                    }
                    """
                        .formatted(issuerUrl, jwksUrl))));
    ISSUER.stubFor(
        get(urlEqualTo(JWKS_PATH))
            .willReturn(okJson(new JWKSet(RSA_KEY.toPublicJWK()).toString())));
    registry.add("spring.security.oauth2.resourceserver.jwt.issuer-uri", () -> issuerUrl);
  }

  @AfterAll
  void stopIssuer() {
    ISSUER.stop();
  }

  @Requirement("RIA-86")
  @Test
  void shouldAcceptAValidTokenFromTheConfiguredIssuer() throws Exception {
    var now = Instant.now();
    var token = signedToken(now.minusSeconds(10), now.plus(Duration.ofMinutes(5)));

    var response = given().port(port).auth().oauth2(token).when().get("/api/v1/me");

    assertThat(response.statusCode()).isEqualTo(200);
  }

  @Requirement("RIA-86")
  @Test
  void shouldRefuseAnExpiredTokenWith401() throws Exception {
    var now = Instant.now();
    var expired = signedToken(now.minus(Duration.ofMinutes(10)), now.minus(Duration.ofMinutes(5)));

    var response = given().port(port).auth().oauth2(expired).when().get("/api/v1/me");

    assertThat(response.statusCode()).isEqualTo(401);
    assertThat(response.header("WWW-Authenticate")).contains("invalid_token");
    assertThat(response.contentType()).startsWith(PROBLEM_JSON);
  }

  private static String signedToken(Instant issuedAt, Instant expiresAt) throws Exception {
    var claims =
        new JWTClaimsSet.Builder()
            .issuer(ISSUER.baseUrl() + REALM_PATH)
            .subject(UUID.randomUUID().toString())
            .issueTime(Date.from(issuedAt))
            .expirationTime(Date.from(expiresAt))
            .claim("realm_access", Map.of("roles", List.of("GUEST")))
            .build();
    var jwt =
        new SignedJWT(
            new JWSHeader.Builder(JWSAlgorithm.RS256)
                .keyID(RSA_KEY.getKeyID())
                .type(JOSEObjectType.JWT)
                .build(),
            claims);
    jwt.sign(new RSASSASigner(RSA_KEY));
    return jwt.serialize();
  }

  private static RSAKey generateKey() {
    try {
      return new RSAKeyGenerator(2048).keyID(UUID.randomUUID().toString()).generate();
    } catch (Exception failure) {
      throw new IllegalStateException("Could not generate test RSA key", failure);
    }
  }
}
