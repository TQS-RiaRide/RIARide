package com.riaride.fleet.internal.domain;

import static org.assertj.core.api.Assertions.assertThat;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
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

  @Requirement("RIA-58")
  @Test
  void shouldNeverChangeStatusOrDockedHub() {
    vehicle.recordTelemetry(reading(MESSAGE_X, NOW, 64, LockState.UNLOCKED, HUB_B), NOW);

    assertThat(vehicle.getStatus()).isEqualTo(VehicleStatus.AVAILABLE);
    assertThat(vehicle.getHubId()).isEqualTo(HUB_A);
    assertThat(vehicle.getReportedHubId()).isEqualTo(HUB_B);
  }
}
