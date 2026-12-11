package com.riaride.accounts.internal.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import java.time.LocalDate;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

// Unit test (Surefire): a stay in progress can be checked out early, which makes today its
// check-out day; a stay that has not started can be cancelled (RIA-1147, BR9, BR1).
class StayChangeTest {

  private static final LocalDate CHECK_IN = LocalDate.of(2026, 12, 1);
  private static final LocalDate CHECK_OUT = LocalDate.of(2026, 12, 5);

  private static Stay stay() {
    return Stay.register(
        UUID.randomUUID(),
        "Rita Almeida",
        new StayCode("K7M3Q9TX"),
        CHECK_IN,
        CHECK_OUT,
        CHECK_IN.minusDays(1));
  }

  // Boundaries: the check-in day and the day before check-out.
  @Requirement("RIA-1147")
  @ParameterizedTest(name = "checked out on {0}")
  @CsvSource({"2026-12-01", "2026-12-03", "2026-12-04"})
  void shouldMakeTodayTheCheckOutDayWhenCheckedOutEarly(LocalDate today) {
    var stay = stay();

    assertThat(stay.checkOutOn(today)).isTrue();

    assertThat(stay.getCheckOut()).isEqualTo(today);
    assertThat(stay.hasEndedOn(today)).isFalse();
    assertThat(stay.hasEndedOn(today.plusDays(1))).isTrue();
  }

  @Requirement("RIA-1147")
  @Test
  void shouldChangeNothingWhenTodayIsAlreadyTheCheckOutDay() {
    var stay = stay();

    assertThat(stay.checkOutOn(CHECK_OUT)).isFalse();

    assertThat(stay.getCheckOut()).isEqualTo(CHECK_OUT);
  }

  @Requirement("RIA-1147")
  @ParameterizedTest(name = "on {0}")
  @CsvSource({"2026-11-30", "2026-12-06"})
  void shouldRefuseCheckOutWhenTheStayIsNotInProgress(LocalDate today) {
    var stay = stay();

    assertThatThrownBy(() -> stay.checkOutOn(today)).isInstanceOf(StayNotInProgressException.class);
    assertThat(stay.getCheckOut()).isEqualTo(CHECK_OUT);
  }

  @Requirement("RIA-1147")
  @Test
  void shouldEndTheStayAtOnceWhenCancelledBeforeItsCheckInDay() {
    var stay = stay();
    var today = CHECK_IN.minusDays(1);

    assertThat(stay.cancelOn(today)).isTrue();

    assertThat(stay.getStatus()).isEqualTo(StayStatus.CANCELLED);
    assertThat(stay.hasEndedOn(today)).isTrue();
  }

  @Requirement("RIA-1147")
  @Test
  void shouldChangeNothingWhenCancelledAgain() {
    var stay = stay();
    stay.cancelOn(CHECK_IN.minusDays(1));

    assertThat(stay.cancelOn(CHECK_IN)).isFalse();
    assertThat(stay.getStatus()).isEqualTo(StayStatus.CANCELLED);
  }

  @Requirement("RIA-1147")
  @ParameterizedTest(name = "on {0}")
  @CsvSource({"2026-12-01", "2026-12-06"})
  void shouldRefuseToCancelAStayThatHasStarted(LocalDate today) {
    var stay = stay();

    assertThatThrownBy(() -> stay.cancelOn(today)).isInstanceOf(StayAlreadyStartedException.class);
    assertThat(stay.getStatus()).isEqualTo(StayStatus.ACTIVE);
  }

  @Requirement("RIA-1147")
  @Test
  void shouldRefuseToCheckOutACancelledStay() {
    var stay = stay();
    stay.cancelOn(CHECK_IN.minusDays(1));

    assertThatThrownBy(() -> stay.checkOutOn(CHECK_IN))
        .isInstanceOf(StayNotInProgressException.class);
  }
}
