package com.riaride.fleet.internal.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.riaride.fleet.VehicleType;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;

// Unit test (Surefire), RIA-3822: swapping a vehicle's battery sets its level to 100 % and
// advances lastTelemetryAt so stale low-battery readings emitted before the swap are ignored.
class VehicleBatterySwapTest {

  private static final UUID HUB = UUID.fromString("00000000-0000-0000-0000-000000000001");
  private static final Instant T0 = Instant.parse("2026-12-18T10:00:00Z");
  private static final Instant T1 = Instant.parse("2026-12-18T10:05:00Z");
  private static final Instant T2 = Instant.parse("2026-12-18T10:06:00Z");

  @Requirement("RIA-3822")
  @Test
  void shouldSetBatteryTo100PercentAndUpdateLastTelemetryTime() {
    var vehicle = Vehicle.register("EB-951", VehicleType.E_BIKE, HUB);
    vehicle.recordBattery(BatteryLevel.of(15), T0, T0);

    vehicle.swapBattery(T1);

    assertThat(vehicle.battery()).isEqualTo(BatteryLevel.of(100));
    assertThat(vehicle.getLastTelemetryAt()).isEqualTo(T1);
  }

  @Requirement("RIA-3822")
  @Test
  void shouldMakeLowBatteryAvailableBikeBookableAgainAfterBatterySwap() {
    var policy = new BookingBatteryPolicy(20);
    var vehicle = Vehicle.register("EB-951", VehicleType.E_BIKE, HUB);
    vehicle.recordBattery(BatteryLevel.of(15), T0, T0);
    assertThat(vehicle.isBookable(policy)).isFalse();

    vehicle.swapBattery(T1);

    assertThat(vehicle.isBookable(policy)).isTrue();
  }

  @Requirement("RIA-3822")
  @Test
  void shouldIgnoreStaleLowBatteryReadingEmittedBeforeTheSwap() {
    var vehicle = Vehicle.register("EB-951", VehicleType.E_BIKE, HUB);
    vehicle.recordBattery(BatteryLevel.of(15), T0, T0);
    vehicle.swapBattery(T1);

    vehicle.recordBattery(BatteryLevel.of(14), T1.minusSeconds(2), T1.plusSeconds(1));

    assertThat(vehicle.battery()).isEqualTo(BatteryLevel.of(100));
  }

  @Requirement("RIA-3822")
  @Test
  void shouldAcceptNewerTelemetryReadingAfterTheSwap() {
    var vehicle = Vehicle.register("EB-951", VehicleType.E_BIKE, HUB);
    vehicle.swapBattery(T1);

    vehicle.recordBattery(BatteryLevel.of(98), T2, T2);

    assertThat(vehicle.battery()).isEqualTo(BatteryLevel.of(98));
  }

  @Requirement("RIA-3822")
  @Test
  void shouldRefuseBatterySwapOnARetiredVehicle() {
    var vehicle = Vehicle.withStatus("EB-951", VehicleType.E_BIKE, null, VehicleStatus.RETIRED);

    assertThatThrownBy(() -> vehicle.swapBattery(T1))
        .isInstanceOf(VehicleStatusChangeRefusedException.class);
    assertThat(vehicle.battery()).isNull();
  }

  @Requirement("RIA-3822")
  @Test
  void shouldRejectANullSwapTime() {
    var vehicle = Vehicle.register("EB-951", VehicleType.E_BIKE, HUB);

    assertThatThrownBy(() -> vehicle.swapBattery(null))
        .isInstanceOf(IllegalArgumentException.class);
  }
}
