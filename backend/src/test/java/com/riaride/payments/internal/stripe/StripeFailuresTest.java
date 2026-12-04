package com.riaride.payments.internal.stripe;

import static org.assertj.core.api.Assertions.assertThat;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.riaride.payments.PermanentPaymentException;
import com.riaride.payments.TransientPaymentException;
import com.stripe.exception.ApiConnectionException;
import com.stripe.exception.ApiException;
import com.stripe.exception.AuthenticationException;
import com.stripe.exception.CardException;
import com.stripe.exception.IdempotencyException;
import com.stripe.exception.InvalidRequestException;
import com.stripe.exception.PermissionException;
import com.stripe.exception.RateLimitException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

// Unit test (Surefire): Stripe errors become transient failures, which the caller may retry,
// or permanent ones, which are final (ADR 0008).
@ExtendWith(OutputCaptureExtension.class)
class StripeFailuresTest {

  @Requirement("RIA-52")
  @Test
  void shouldClassifyDeclinedCardAsPermanentWithItsCode() {
    var declined =
        new CardException(
            "Your card was declined.",
            "req_1",
            "card_declined",
            null,
            "generic_decline",
            null,
            402,
            null);

    var failure = StripeFailures.classify(declined);

    assertThat(failure).isInstanceOf(PermanentPaymentException.class);
    assertThat(failure.reason()).isEqualTo("card_declined");
  }

  @Requirement("RIA-52")
  @Test
  void shouldClassifyAuthenticationRequiredAsPermanent() {
    var authenticationRequired =
        new CardException(
            "This payment requires authentication.",
            "req_2",
            "authentication_required",
            null,
            "authentication_required",
            null,
            402,
            null);

    var failure = StripeFailures.classify(authenticationRequired);

    assertThat(failure).isInstanceOf(PermanentPaymentException.class);
    assertThat(failure.reason()).isEqualTo("authentication_required");
  }

  @Requirement("RIA-52")
  @Test
  void shouldClassifyRateLimitAsTransient() {
    var rateLimited =
        new RateLimitException("Too many requests", "req_3", "rate_limit", null, 429, null);

    assertThat(StripeFailures.classify(rateLimited)).isInstanceOf(TransientPaymentException.class);
  }

  @Requirement("RIA-52")
  @Test
  void shouldClassifyNetworkErrorAsTransient() {
    var network = new ApiConnectionException("Connection reset");

    assertThat(StripeFailures.classify(network)).isInstanceOf(TransientPaymentException.class);
  }

  @Requirement("RIA-52")
  @Test
  void shouldClassifyStripeServerErrorAsTransient() {
    var serverError = new ApiException("Internal error", "req_4", null, 500, null);

    assertThat(StripeFailures.classify(serverError)).isInstanceOf(TransientPaymentException.class);
  }

  @Requirement("RIA-52")
  @Test
  void shouldClassifyInvalidRequestAsPermanent() {
    var invalid =
        new InvalidRequestException(
            "No such payment_intent", "req_5", "resource_missing", null, 404, null);

    assertThat(StripeFailures.classify(invalid)).isInstanceOf(PermanentPaymentException.class);
  }

  // A wrong, revoked or expired API key is the backend's configuration, not the guest's card: the
  // charge can succeed once the key is fixed, so it is retried like an outage (RIA-191).
  @Requirement("RIA-52")
  @Test
  void shouldClassifyInvalidApiKeyAsTransient() {
    var badKey = new AuthenticationException("Invalid API Key provided", "req_6", null, 401);

    assertThat(StripeFailures.classify(badKey)).isInstanceOf(TransientPaymentException.class);
  }

  // A restricted key without the permission the request needs is a configuration error too.
  @Requirement("RIA-52")
  @Test
  void shouldClassifyKeyWithoutPermissionAsTransient() {
    var restrictedKey =
        new PermissionException(
            "The provided key does not have the required permissions", "req_10", null, 403);

    assertThat(StripeFailures.classify(restrictedKey))
        .isInstanceOf(TransientPaymentException.class);
  }

  // Nothing else tells the team that the key is wrong, so it is logged as an error, without the
  // Stripe message, which can repeat the key.
  @Requirement("RIA-52")
  @Test
  void shouldLogAnErrorWhenStripeRefusesTheApiKey(CapturedOutput output) {
    var badKey =
        new AuthenticationException(
            "Invalid API Key provided: sk_test_secret", "req_11", null, 401);

    StripeFailures.classify(badKey);

    assertThat(output.getAll())
        .contains("ERROR")
        .contains("req_11")
        .doesNotContain("sk_test_secret");
  }

  @Requirement("RIA-52")
  @Test
  void shouldNotLogAnErrorWhenTheCardIsDeclined(CapturedOutput output) {
    var declined =
        new CardException(
            "Your card was declined.",
            "req_12",
            "card_declined",
            null,
            "generic_decline",
            null,
            402,
            null);

    StripeFailures.classify(declined);

    assertThat(output.getAll()).doesNotContain("ERROR");
  }

  @Requirement("RIA-52")
  @Test
  void shouldClassifyReusedIdempotencyKeyAsPermanent() {
    // Same key, different parameters: a programming error that a retry repeats.
    var reused =
        new IdempotencyException(
            "Keys for idempotent requests can only be used with the same parameters",
            "req_7",
            null,
            400);

    assertThat(StripeFailures.classify(reused)).isInstanceOf(PermanentPaymentException.class);
  }

  // Stripe returns 409 while a request with the same key is still in flight; retrying with the
  // same key is safe and returns the original result.
  @Requirement("RIA-52")
  @Test
  void shouldClassifyIdempotencyKeyInUseAsTransient() {
    var inFlight =
        new IdempotencyException(
            "There is currently another in-progress request using this key",
            "req_8",
            "idempotency_key_in_use",
            409);

    assertThat(StripeFailures.classify(inFlight)).isInstanceOf(TransientPaymentException.class);
  }

  // Stripe's own message can repeat the API key, so the Stripe exception is not kept as the cause:
  // a logged stack trace would show it.
  @Requirement("RIA-52")
  @Test
  void shouldNotKeepTheStripeErrorWhoseMessageMayRepeatTheKey() {
    var badKey =
        new AuthenticationException("Invalid API Key provided: sk_test_secret", "req_9", null, 401);

    var failure = StripeFailures.classify(badKey);

    assertThat(failure.getCause()).isNull();
    assertThat(failure.getMessage())
        .doesNotContain("sk_test_secret")
        .contains("req_9")
        .contains("401");
  }
}
