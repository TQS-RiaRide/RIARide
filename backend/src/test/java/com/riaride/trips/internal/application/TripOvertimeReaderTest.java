package com.riaride.trips.internal.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.riaride.fleet.ReservedVehicle;
import com.riaride.fleet.VehicleType;
import com.riaride.passes.PassLimits;
import com.riaride.passes.PassUsage;
import com.riaride.passes.UsageRules;
import com.riaride.payments.OvertimeChargeResult;
import com.riaride.payments.OvertimeCharges;
import com.riaride.trips.internal.domain.Reservation;
import com.riaride.trips.internal.domain.Trip;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

// Unit test (Surefire): what a guest is told about a trip's overtime (RIA-88, RIA-89). Once the
// trip is in use: when overtime starts, the earliest of the maximum duration in force at the start,
// the pass expiry and the end of the stay, so the trip screen can count from it. Once it ended:
// the blocks and amount, and whether the charge is still being made (PENDING), was charged, or was
// left unpaid. Nothing is computed for a trip that never started.
@ExtendWith(MockitoExtension.class)
class TripOvertimeReaderTest {

  private static final Instant STARTED = Instant.parse("2026-11-30T10:00:00Z");
  private static final Instant FAR = Instant.parse("2026-12-03T00:00:00Z");
  private static final UUID GUEST = UUID.fromString("00000000-0000-0000-0000-0000000c0001");
  private static final UUID PASS = UUID.fromString("0ca7add9-0d29-380f-80b5-f8bed8397bea");
  private static final UUID VEHICLE = UUID.fromString("00000000-0000-0000-0000-0000000e0301");
  private static final UUID START_HUB = UUID.fromString("00000000-0000-0000-0000-00000000a001");
  private static final UUID END_HUB = UUID.fromString("00000000-0000-0000-0000-00000000a002");
  private static final OvertimeProperties OVERTIME =
      new OvertimeProperties(Duration.ZERO, 200, Duration.ofMinutes(1), 5);

  @Mock private PassUsage passes;

  @Mock private OvertimeCharges charges;

  @Mock private UsageRules rules;

  private TripOvertimeReader reader;
  private Trip trip;

  @BeforeEach
  void setUp() {
    reader = new TripOvertimeReader(passes, charges, rules, OVERTIME);
    var requested = STARTED.minusSeconds(5);
    var reservation =
        Reservation.hold(
            PASS,
            new ReservedVehicle(VEHICLE, "EB-301", VehicleType.E_BIKE, START_HUB),
            requested,
            Duration.ofMinutes(15));
    trip = Trip.requestStart(reservation, GUEST, requested);
  }

  private void inUse(PassLimits limits) {
    trip.confirmUnlock(STARTED.minusSeconds(5), STARTED, Duration.ofSeconds(30));
    when(passes.limitsOf(PASS)).thenReturn(limits);
    when(rules.maxTripDurationAt(STARTED)).thenReturn(Duration.ofHours(3));
  }

  private void endedAfter(Duration length) {
    inUse(new PassLimits(FAR, FAR));
    trip.end(END_HUB, STARTED.plus(length));
  }

  private String overtimeKey() {
    return "trip-" + trip.getId() + ":overtime";
  }

  @Requirement("RIA-88")
  @Test
  void shouldSayNothingAboutATripThatHasNotStarted() {
    assertThat(reader.of(trip)).isEmpty();

    verifyNoInteractions(passes, charges, rules);
  }

  @Requirement("RIA-88")
  @Test
  void shouldStartOvertimeAfterTheMaximumDurationOfATripInUse() {
    inUse(new PassLimits(FAR, FAR));

    var overtime = reader.of(trip).orElseThrow();

    assertThat(overtime.startsAt()).isEqualTo(Instant.parse("2026-11-30T13:00:00Z"));
    assertThat(overtime.outcome()).isNull();
    verifyNoInteractions(charges);
  }

  // BR8: the pass expires before the maximum duration is reached.
  @Requirement("RIA-89")
  @Test
  void shouldStartOvertimeWhenThePassExpiresIfThatComesFirst() {
    var expires = Instant.parse("2026-11-30T11:30:00Z");
    inUse(new PassLimits(expires, FAR));

    assertThat(reader.of(trip).orElseThrow().startsAt()).isEqualTo(expires);
  }

  // RIA-96: the maximum duration is the one in force when the trip started.
  @Requirement("RIA-88")
  @Test
  void shouldUseTheMaximumDurationInForceWhenTheTripStarted() {
    trip.confirmUnlock(STARTED.minusSeconds(5), STARTED, Duration.ofSeconds(30));
    when(passes.limitsOf(PASS)).thenReturn(new PassLimits(FAR, FAR));
    when(rules.maxTripDurationAt(STARTED)).thenReturn(Duration.ofHours(2));

    assertThat(reader.of(trip).orElseThrow().startsAt())
        .isEqualTo(Instant.parse("2026-11-30T12:00:00Z"));
  }

  @Requirement("RIA-88")
  @Test
  void shouldReportNoOvertimeForATripWithinTheLimits() {
    endedAfter(Duration.ofHours(3));

    var outcome = reader.of(trip).orElseThrow().outcome();

    assertThat(outcome).isEqualTo(new OvertimeOutcome(0, 0, OvertimeStatus.NONE));
    verifyNoInteractions(charges);
  }

  @Requirement("RIA-88")
  @Test
  void shouldReportAChargedOvertime() {
    endedAfter(Duration.ofMinutes(200));
    when(charges.resultOf(overtimeKey())).thenReturn(Optional.of(OvertimeChargeResult.CHARGED));

    assertThat(reader.of(trip).orElseThrow().outcome())
        .isEqualTo(new OvertimeOutcome(2, 400, OvertimeStatus.CHARGED));
  }

  @Requirement("RIA-88")
  @Test
  void shouldReportAnOvertimeLeftUnpaid() {
    endedAfter(Duration.ofMinutes(200));
    when(charges.resultOf(overtimeKey())).thenReturn(Optional.of(OvertimeChargeResult.FAILED));

    assertThat(reader.of(trip).orElseThrow().outcome())
        .isEqualTo(new OvertimeOutcome(2, 400, OvertimeStatus.UNPAID));
  }

  // The charge is made after the trip ends, and retried while the payment provider is down.
  @Requirement("RIA-88")
  @Test
  void shouldReportAnOvertimeStillBeingCharged() {
    endedAfter(Duration.ofMinutes(200));
    when(charges.resultOf(overtimeKey())).thenReturn(Optional.empty());

    assertThat(reader.of(trip).orElseThrow().outcome())
        .isEqualTo(new OvertimeOutcome(2, 400, OvertimeStatus.PENDING));
  }

  // #131 review: the overtime recorded when the trip ended is used, not today's settings.
  @Requirement("RIA-114")
  @Test
  void shouldGiveTheOvertimeRecordedWhenTheTripEnded() {
    trip.confirmUnlock(STARTED.minusSeconds(5), STARTED, Duration.ofSeconds(30));
    trip.end(END_HUB, STARTED.plus(Duration.ofMinutes(200)));
    trip.recordOvertime(600);

    assertThat(reader.overtimeCentsOf(trip)).isEqualTo(600);
    verifyNoInteractions(passes, rules);
  }

  // A trip that ended before the overtime was recorded on it: computed as the charge does.
  @Requirement("RIA-114")
  @Test
  void shouldComputeTheOvertimeOfATripWithNoneRecorded() {
    endedAfter(Duration.ofMinutes(200));

    assertThat(reader.overtimeCentsOf(trip)).isEqualTo(400);
  }

  // RIA-1126: the guest sees the amount recorded when the trip ended, which is the one charged, not
  // what today's price would give.
  @Requirement("RIA-114")
  @Test
  void shouldShowTheRecordedAmountWhenThePriceChangedAfterTheTripEnded() {
    endedAfter(Duration.ofMinutes(200));
    trip.recordOvertime(600);
    when(charges.resultOf(overtimeKey())).thenReturn(Optional.of(OvertimeChargeResult.CHARGED));

    assertThat(reader.of(trip).orElseThrow().outcome())
        .isEqualTo(new OvertimeOutcome(2, 600, OvertimeStatus.CHARGED));
  }

  // RIA-1126: today's grace would cover the whole overtime, but the trip was charged for it.
  @Requirement("RIA-114")
  @Test
  void shouldShowTheRecordedAmountWhenALongerGraceWouldNowCoverTheTrip() {
    var longerGrace = new OvertimeProperties(Duration.ofMinutes(30), 200, Duration.ofMinutes(1), 5);
    reader = new TripOvertimeReader(passes, charges, rules, longerGrace);
    endedAfter(Duration.ofMinutes(200));
    trip.recordOvertime(400);
    when(charges.resultOf(overtimeKey())).thenReturn(Optional.of(OvertimeChargeResult.CHARGED));

    var outcome = reader.of(trip).orElseThrow().outcome();

    assertThat(outcome.amountCents()).isEqualTo(400);
    assertThat(outcome.status()).isEqualTo(OvertimeStatus.CHARGED);
  }

  // RIA-1126: nothing was due when the trip ended, so there is no charge to wait for.
  @Requirement("RIA-114")
  @Test
  void shouldReportNoOvertimeWhenTheTripRecordedNone() {
    endedAfter(Duration.ofMinutes(200));
    trip.recordOvertime(0);

    var outcome = reader.of(trip).orElseThrow().outcome();

    assertThat(outcome.amountCents()).isZero();
    assertThat(outcome.status()).isEqualTo(OvertimeStatus.NONE);
    verifyNoInteractions(charges);
  }
}
