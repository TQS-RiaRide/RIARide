package com.riaride.passes.internal.domain;

import static org.assertj.core.api.Assertions.assertThat;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

// Unit test (Surefire): BR2 and BR9 when the guest is checked out early (RIA-1147): no pass lasts
// past the new end of the stay.
class PassStayShortenedTest {

  private static final UUID GUEST = UUID.fromString("5b7f0c2e-0d1a-4a7e-9a55-3c2d1e0f4a11");
  private static final Instant FIRST_TRIP = Instant.parse("2026-11-30T15:00:00Z");
  private static final Instant STAY_ENDS = Instant.parse("2026-12-03T00:00:00Z");
  private static final Instant NEW_END = Instant.parse("2026-12-01T00:00:00Z");

  private static Pass paidPass(PassType type) {
    var pass =
        Pass.purchase(GUEST, new PassPrice(type, 2500, 5000), GUEST + ":purchase-1", STAY_ENDS);
    pass.confirmPayment();
    return pass;
  }

  @Requirement("RIA-1147")
  @ParameterizedTest
  @EnumSource(PassType.class)
  void shouldCapTheExpiryOfAnActivePassAtTheNewEndOfTheStay(PassType type) {
    var pass = paidPass(type);
    pass.activate(FIRST_TRIP);

    pass.endStayNoLaterThan(NEW_END);

    assertThat(pass.getStayEndsAt()).isEqualTo(NEW_END);
    assertThat(pass.getExpiresAt()).isEqualTo(NEW_END);
  }

  // A pass that already expires before the new end keeps its own expiry (BR2).
  @Requirement("RIA-1147")
  @Test
  void shouldKeepAnExpiryThatComesBeforeTheNewEndOfTheStay() {
    var pass = paidPass(PassType.ONE_DAY);
    var firstTrip = FIRST_TRIP.minus(Duration.ofDays(1));
    pass.activate(firstTrip);

    pass.endStayNoLaterThan(NEW_END);

    assertThat(pass.getExpiresAt()).isEqualTo(firstTrip.plus(Duration.ofHours(24)));
  }

  @Requirement("RIA-1147")
  @Test
  void shouldEndAnUnusedPassWithTheShorterStayWhenItIsLaterActivated() {
    var pass = paidPass(PassType.THREE_DAY);

    pass.endStayNoLaterThan(NEW_END);
    pass.activate(FIRST_TRIP);

    assertThat(pass.getExpiresAt()).isEqualTo(NEW_END);
  }

  @Requirement("RIA-1147")
  @Test
  void shouldNeverExtendAStay() {
    var pass = paidPass(PassType.STAY);

    pass.endStayNoLaterThan(STAY_ENDS.plus(Duration.ofDays(1)));

    assertThat(pass.getStayEndsAt()).isEqualTo(STAY_ENDS);
  }
}
