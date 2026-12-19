package com.riaride.fleet.internal.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.riaride.fleet.VehicleNotBookableException;
import com.riaride.fleet.VehicleType;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;

// Unit test (Surefire): a vehicle keeps its latest telemetry state (RIA-58). A repeated message
// (QoS 1 redelivery), a reading older than the last one and a reading from more than a minute
// ahead are ignored, and telemetry never changes the lifecycle status or the hub it is docked at.
class VehicleTelemetryTest {

  private static final UUID HUB_A = UUID.fromString("00000000-0000-0000-0000-00000000a581");
  private static final UUID HUB_B = UUID.fromString("00000000-0000-0000-0000-00000000a582");
  private static final UUID MESSAGE_X = UUID.fromString("3f6c1d2e-7a4b-4c1d-9e2f-0a1b2c3d4e5f");
  private static final UUID MESSAGE_Y = UUID.fromString("9a1b2c3d-4e5f-4a6b-8c7d-0e1f2a3b4c5d");
  private static final Instant NOW = Instant.parse("2026-11-30T10:00:00Z");

  private final Vehicle vehicle = Vehicle.register("EB-501", VehicleType.E_BIKE, HUB_A);

  private static TelemetryReading reading(
      UUID messageId, Instant readAt, int battery, LockState lockState, UUID hubId) {
    return new TelemetryReading(
        messageId, readAt, BatteryLevel.of(battery), lockState, hubId, 40.64, -8.65);
  }

  @Requirement("RIA-58")
  @Test
  void shouldStoreBatteryLockPositionAndReportedHub() {
    vehicle.recordTelemetry(reading(MESSAGE_X, NOW, 64, LockState.LOCKED, HUB_A), NOW);

    assertThat(vehicle.battery()).isEqualTo(BatteryLevel.of(64));
    assertThat(vehicle.getLockState()).isEqualTo(LockState.LOCKED);
    assertThat(vehicle.getReportedHubId()).isEqualTo(HUB_A);
    assertThat(vehicle.getLatitude()).isEqualTo(40.64);
    assertThat(vehicle.getLongitude()).isEqualTo(-8.65);
    assertThat(vehicle.getLastTelemetryAt()).isEqualTo(NOW);
  }

  @Requirement("RIA-58")
  @Test
  void shouldIgnoreARepeatedMessageId() {
    vehicle.recordTelemetry(
        reading(MESSAGE_X, NOW.minusSeconds(10), 64, LockState.LOCKED, HUB_A), NOW);

    vehicle.recordTelemetry(reading(MESSAGE_X, NOW, 30, LockState.UNLOCKED, null), NOW);

    assertThat(vehicle.battery()).isEqualTo(BatteryLevel.of(64));
    assertThat(vehicle.getLockState()).isEqualTo(LockState.LOCKED);
    assertThat(vehicle.getLastTelemetryAt()).isEqualTo(NOW.minusSeconds(10));
  }

  @Requirement("RIA-58")
  @Test
  void shouldIgnoreAReadingOlderThanTheLastOne() {
    vehicle.recordTelemetry(reading(MESSAGE_X, NOW, 50, LockState.UNLOCKED, null), NOW);

    vehicle.recordTelemetry(
        reading(MESSAGE_Y, NOW.minusSeconds(1), 90, LockState.LOCKED, HUB_A), NOW);

    assertThat(vehicle.battery()).isEqualTo(BatteryLevel.of(50));
    assertThat(vehicle.getLockState()).isEqualTo(LockState.UNLOCKED);
    assertThat(vehicle.getReportedHubId()).isNull();
  }

  @Requirement("RIA-58")
  @Test
  void shouldApplyAReadingWithTheSameTimeButAnotherMessageId() {
    vehicle.recordTelemetry(reading(MESSAGE_X, NOW, 64, LockState.LOCKED, HUB_A), NOW);

    vehicle.recordTelemetry(reading(MESSAGE_Y, NOW, 63, LockState.LOCKED, HUB_A), NOW);

    assertThat(vehicle.battery()).isEqualTo(BatteryLevel.of(63));
  }

  @Requirement("RIA-58")
  @Test
  void shouldApplyAReadingAtTheEdgeOfTheClockSkewAllowance() {
    vehicle.recordTelemetry(
        reading(MESSAGE_X, NOW.plusSeconds(60), 64, LockState.LOCKED, HUB_A), NOW);

    assertThat(vehicle.battery()).isEqualTo(BatteryLevel.of(64));
  }

  @Requirement("RIA-58")
  @Test
  void shouldIgnoreAReadingFromMoreThanAMinuteAhead() {
    vehicle.recordTelemetry(
        reading(MESSAGE_X, NOW.plusSeconds(61), 64, LockState.LOCKED, HUB_A), NOW);

    assertThat(vehicle.battery()).isNull();
    assertThat(vehicle.getLockState()).isNull();
    assertThat(vehicle.getLastTelemetryAt()).isNull();
  }

  // RIA-1158: a reading up to a minute ahead is applied with the server's now as its time, so the
  // reading that follows it, stamped by a correct clock, is applied too.
  @Requirement("RIA-58")
  @Test
  void shouldApplyACurrentReadingAfterOneStampedAheadOfTheServerClock() {
    vehicle.recordTelemetry(
        reading(MESSAGE_X, NOW.plusSeconds(50), 52, LockState.LOCKED, HUB_A), NOW);

    vehicle.recordTelemetry(
        reading(MESSAGE_Y, NOW.plusSeconds(1), 15, LockState.UNLOCKED, null), NOW.plusSeconds(1));

    assertThat(vehicle.battery()).isEqualTo(BatteryLevel.of(15));
    assertThat(vehicle.getLockState()).isEqualTo(LockState.UNLOCKED);
    assertThat(vehicle.getLastTelemetryAt()).isEqualTo(NOW.plusSeconds(1));
  }

  @Requirement("RIA-58")
  @Test
  void shouldNeverChangeStatusOrDockedHub() {
    vehicle.recordTelemetry(reading(MESSAGE_X, NOW, 64, LockState.UNLOCKED, HUB_B), NOW);

    assertThat(vehicle.getStatus()).isEqualTo(VehicleStatus.AVAILABLE);
    assertThat(vehicle.getHubId()).isEqualTo(HUB_A);
    assertThat(vehicle.getReportedHubId()).isEqualTo(HUB_B);
  }

  // RIA-1134: a docked bike that reports itself unlocked is no longer where a guest would look
  // for it, so it is not offered until it reports itself locked again.
  @Requirement("RIA-58")
  @Test
  void shouldNotBeBookableWhileADockedBikeReportsItselfUnlocked() {
    var policy = new BookingBatteryPolicy(20);
    vehicle.recordTelemetry(reading(MESSAGE_X, NOW, 80, LockState.UNLOCKED, null), NOW);

    assertThat(vehicle.isBookable(policy)).isFalse();
    assertThatThrownBy(() -> vehicle.reserve(policy))
        .isInstanceOf(VehicleNotBookableException.class);

    vehicle.recordTelemetry(
        reading(MESSAGE_Y, NOW.plusSeconds(5), 80, LockState.LOCKED, HUB_A), NOW.plusSeconds(5));

    assertThat(vehicle.isBookable(policy)).isTrue();
  }

  // RIA-1159: the listener learns why a reading was not applied, so the clock rule lives here only.
  @Requirement("RIA-58")
  @Test
  void shouldTellThatAReadingWasApplied() {
    var outcome =
        vehicle.recordTelemetry(reading(MESSAGE_X, NOW, 64, LockState.LOCKED, HUB_A), NOW);

    assertThat(outcome).isEqualTo(TelemetryOutcome.APPLIED);
  }

  @Requirement("RIA-58")
  @Test
  void shouldTellThatARepeatedMessageWasNotApplied() {
    vehicle.recordTelemetry(reading(MESSAGE_X, NOW, 64, LockState.LOCKED, HUB_A), NOW);

    var outcome =
        vehicle.recordTelemetry(reading(MESSAGE_X, NOW, 64, LockState.LOCKED, HUB_A), NOW);

    assertThat(outcome).isEqualTo(TelemetryOutcome.REPEATED);
  }

  @Requirement("RIA-58")
  @Test
  void shouldTellThatAnOlderReadingWasNotApplied() {
    vehicle.recordTelemetry(reading(MESSAGE_X, NOW, 64, LockState.LOCKED, HUB_A), NOW);

    var outcome =
        vehicle.recordTelemetry(
            reading(MESSAGE_Y, NOW.minusSeconds(1), 90, LockState.LOCKED, HUB_A), NOW);

    assertThat(outcome).isEqualTo(TelemetryOutcome.OUT_OF_ORDER);
  }

  @Requirement("RIA-58")
  @Test
  void shouldTellThatAReadingFromMoreThanAMinuteAheadWasNotApplied() {
    var outcome =
        vehicle.recordTelemetry(
            reading(MESSAGE_X, NOW.plusSeconds(61), 64, LockState.LOCKED, HUB_A), NOW);

    assertThat(outcome).isEqualTo(TelemetryOutcome.AHEAD_OF_CLOCK);
  }

  @Requirement("RIA-58")
  @Test
  void shouldTellThatAReadingExactlyAMinuteAheadWasApplied() {
    var outcome =
        vehicle.recordTelemetry(
            reading(MESSAGE_X, NOW.plusSeconds(60), 64, LockState.LOCKED, HUB_A), NOW);

    assertThat(outcome).isEqualTo(TelemetryOutcome.APPLIED);
  }

  // The ride's last readings say UNLOCKED; once docked, the bike is offered again before the
  // next reading arrives, as it is locked at the hub when the trip ends.
  @Requirement("RIA-58")
  @Test
  void shouldBeBookableOnceItsRideEndsBeforeTheNextReading() {
    var policy = new BookingBatteryPolicy(20);
    vehicle.recordTelemetry(reading(MESSAGE_X, NOW, 80, LockState.LOCKED, HUB_A), NOW);
    vehicle.reserve(policy);
    vehicle.startRide();
    vehicle.recordTelemetry(
        reading(MESSAGE_Y, NOW.plusSeconds(60), 75, LockState.UNLOCKED, null), NOW.plusSeconds(60));

    vehicle.endRide(HUB_B);

    assertThat(vehicle.isBookable(policy)).isTrue();
  }

  // RIA-1135: a bike that reports another hub is not where a guest would look for it.
  @Requirement("RIA-58")
  @Test
  void shouldNotBeBookableWhileItReportsAnotherHub() {
    var policy = new BookingBatteryPolicy(20);
    vehicle.recordTelemetry(reading(MESSAGE_X, NOW, 80, LockState.LOCKED, HUB_B), NOW);

    assertThat(vehicle.isBookable(policy)).isFalse();

    vehicle.recordTelemetry(
        reading(MESSAGE_Y, NOW.plusSeconds(5), 80, LockState.LOCKED, HUB_A), NOW.plusSeconds(5));

    assertThat(vehicle.isBookable(policy)).isTrue();
  }

  // The simulator may leave the hub out; only a different hub is a reason to hold the bike back.
  @Requirement("RIA-58")
  @Test
  void shouldStayBookableWhenItReportsNoHub() {
    vehicle.recordTelemetry(reading(MESSAGE_X, NOW, 80, LockState.LOCKED, null), NOW);

    assertThat(vehicle.isBookable(new BookingBatteryPolicy(20))).isTrue();
  }

  // The ride's readings name no hub; once docked at another hub, the bike is offered there
  // before its next reading.
  @Requirement("RIA-58")
  @Test
  void shouldBeBookableAtTheHubItWasReturnedToBeforeItReportsIt() {
    var policy = new BookingBatteryPolicy(20);
    vehicle.recordTelemetry(reading(MESSAGE_X, NOW, 80, LockState.LOCKED, HUB_A), NOW);
    vehicle.reserve(policy);
    vehicle.startRide();

    vehicle.endRide(HUB_B);

    assertThat(vehicle.isBookable(policy)).isTrue();
  }

  // RIA-1135: a docked bike locked at another hub (for example the simulator restarted with its
  // own fleet file) is sent back to its hub, so its next reading names it and it is offered again.
  @Requirement("RIA-58")
  @Test
  void shouldBeLockedAtAnotherHubWhenALockedReadingNamesAnotherHub() {
    vehicle.recordTelemetry(reading(MESSAGE_X, NOW, 80, LockState.LOCKED, HUB_B), NOW);

    assertThat(vehicle.isLockedAtAnotherHub()).isTrue();
  }

  @Requirement("RIA-58")
  @Test
  void shouldNotBeLockedAtAnotherHubWhenItReportsItsOwnHubOrNone() {
    vehicle.recordTelemetry(reading(MESSAGE_X, NOW, 80, LockState.LOCKED, HUB_A), NOW);
    var atItsHub = vehicle.isLockedAtAnotherHub();

    vehicle.recordTelemetry(
        reading(MESSAGE_Y, NOW.plusSeconds(5), 80, LockState.LOCKED, null), NOW.plusSeconds(5));

    assertThat(atItsHub).isFalse();
    assertThat(vehicle.isLockedAtAnotherHub()).isFalse();
  }

  // An unlocked bike is RIA-1134's case: the trips module locks it at its hub.
  @Requirement("RIA-58")
  @Test
  void shouldNotBeLockedAtAnotherHubWhileItReportsItselfUnlocked() {
    vehicle.recordTelemetry(reading(MESSAGE_X, NOW, 80, LockState.UNLOCKED, HUB_B), NOW);

    assertThat(vehicle.isLockedAtAnotherHub()).isFalse();
  }

  // A reserved bike is about to be unlocked for its trip; a LOCK sent now could arrive after the
  // UNLOCK and lock it under the guest.
  @Requirement("RIA-58")
  @Test
  void shouldNotBeLockedAtAnotherHubWhileReserved() {
    vehicle.recordTelemetry(reading(MESSAGE_X, NOW, 80, LockState.LOCKED, HUB_A), NOW);
    vehicle.reserve(new BookingBatteryPolicy(20));

    vehicle.recordTelemetry(
        reading(MESSAGE_Y, NOW.plusSeconds(5), 80, LockState.LOCKED, HUB_B), NOW.plusSeconds(5));

    assertThat(vehicle.isLockedAtAnotherHub()).isFalse();
  }

  // A bike in maintenance is still docked at its hub, where the technician looks for it.
  @Requirement("RIA-58")
  @Test
  void shouldBeLockedAtAnotherHubWhileInMaintenance() {
    vehicle.changeStatusAsOperator(VehicleStatus.MAINTENANCE);

    vehicle.recordTelemetry(reading(MESSAGE_X, NOW, 80, LockState.LOCKED, HUB_B), NOW);

    assertThat(vehicle.isLockedAtAnotherHub()).isTrue();
  }
}
