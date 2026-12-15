package com.riaride.fleet.internal.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;
import com.riaride.fleet.internal.domain.BatteryLevel;
import com.riaride.fleet.internal.domain.LockState;
import com.riaride.fleet.internal.domain.Vehicle;
import com.riaride.fleet.internal.domain.VehicleStatus;
import com.riaride.fleet.internal.domain.VehicleType;
import com.riaride.fleet.internal.persistence.VehicleRepository;
import com.riaride.telemetry.VehicleTelemetryReceived;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.ApplicationEventPublisher;

// Unit test (Surefire): the fleet keeps each vehicle's latest battery (RIA-59), lock state,
// position and reported hub (RIA-58) from telemetry, and sends a docked bike locked at another hub
// back to its own (RIA-1135).
@ExtendWith(OutputCaptureExtension.class)
class VehicleTelemetryListenerTest {

  private static final Instant EMITTED_AT = Instant.parse("2026-11-30T10:00:05Z");

  private final VehicleRepository vehicles = mock(VehicleRepository.class);
  private final ApplicationEventPublisher events = mock(ApplicationEventPublisher.class);
  private final VehicleTelemetryListener listener =
      new VehicleTelemetryListener(vehicles, events, Clock.fixed(EMITTED_AT, ZoneOffset.UTC));

  private static final String MESSAGE_1 = "1c2d3e4f-5a6b-4c7d-8e9f-0a1b2c3d4e51";
  private static final String MESSAGE_2 = "1c2d3e4f-5a6b-4c7d-8e9f-0a1b2c3d4e52";
  private static final String MESSAGE_3 = "1c2d3e4f-5a6b-4c7d-8e9f-0a1b2c3d4e53";

  private static VehicleTelemetryReceived stamped(String code, String messageId, Instant at) {
    return new VehicleTelemetryReceived(code, messageId, at, 64, null, "LOCKED", 40.6405, -8.6538);
  }

  private static long warningsAhead(CapturedOutput output) {
    return output
        .getAll()
        .lines()
        .filter(line -> line.contains("WARN") && line.contains("ahead of the server clock"))
        .count();
  }

  private static VehicleTelemetryReceived reading(String code, int batteryPct) {
    return new VehicleTelemetryReceived(
        code,
        "3f6c1d2e-7a4b-4c1d-9e2f-0a1b2c3d4e5f",
        EMITTED_AT,
        batteryPct,
        null,
        "LOCKED",
        40.6405,
        -8.6538);
  }

  @Requirement("RIA-59")
  @Test
  void shouldRecordTheReportedBatteryAndKeepTheStatus() {
    var vehicle = Vehicle.register("EB-601", VehicleType.E_BIKE, UUID.randomUUID());
    vehicle.recordBattery(
        BatteryLevel.of(80), EMITTED_AT.minusSeconds(5), EMITTED_AT.minusSeconds(5));
    when(vehicles.findByCodeForUpdate("EB-601")).thenReturn(Optional.of(vehicle));

    listener.on(reading("EB-601", 18));

    assertThat(vehicle.battery()).isEqualTo(BatteryLevel.of(18));
    assertThat(vehicle.getLastTelemetryAt()).isEqualTo(EMITTED_AT);
    assertThat(vehicle.getStatus()).isEqualTo(VehicleStatus.AVAILABLE);
  }

  @Requirement("RIA-59")
  @Test
  void shouldIgnoreAReadingStampedADayAheadOfTheServerClock() {
    var vehicle = Vehicle.register("EB-601", VehicleType.E_BIKE, UUID.randomUUID());
    vehicle.recordBattery(
        BatteryLevel.of(80), EMITTED_AT.minusSeconds(5), EMITTED_AT.minusSeconds(5));
    when(vehicles.findByCodeForUpdate("EB-601")).thenReturn(Optional.of(vehicle));
    var fromTheFuture =
        new VehicleTelemetryReceived(
            "EB-601",
            "9a1b2c3d-4e5f-4a6b-8c7d-0e1f2a3b4c5d",
            EMITTED_AT.plusSeconds(86_400),
            18,
            null,
            "LOCKED",
            40.6405,
            -8.6538);

    listener.on(fromTheFuture);

    assertThat(vehicle.battery()).isEqualTo(BatteryLevel.of(80));
    assertThat(vehicle.getLastTelemetryAt()).isEqualTo(EMITTED_AT.minusSeconds(5));
  }

  // RIA-1159: a reading dropped as far-future leaves a WARN, so a simulator with a wrong clock is
  // seen in the logs and not only as missing readings.
  @Requirement("RIA-58")
  @Test
  void shouldLogAWarningWhenAReadingIsTooFarAheadOfTheServerClock(CapturedOutput output) {
    var vehicle = Vehicle.register("EB-601", VehicleType.E_BIKE, UUID.randomUUID());
    when(vehicles.findByCodeForUpdate("EB-601")).thenReturn(Optional.of(vehicle));
    var fromTheFuture =
        new VehicleTelemetryReceived(
            "EB-601",
            "9a1b2c3d-4e5f-4a6b-8c7d-0e1f2a3b4c5d",
            EMITTED_AT.plusSeconds(180),
            64,
            null,
            "LOCKED",
            40.6405,
            -8.6538);

    listener.on(fromTheFuture);

    assertThat(vehicle.battery()).isNull();
    assertThat(output.getAll())
        .contains("WARN")
        .contains("EB-601")
        .contains("ahead of the server clock");
  }

  // RIA-1159: a simulator with a wrong clock sends a reading per bike every 5 s; one warning per
  // bike is enough until its readings are applied again.
  @Requirement("RIA-59")
  @Test
  void shouldWarnOnceWhileAVehicleKeepsSendingReadingsAheadOfTheServerClock(CapturedOutput output) {
    var vehicle = Vehicle.register("EB-601", VehicleType.E_BIKE, UUID.randomUUID());
    when(vehicles.findByCodeForUpdate("EB-601")).thenReturn(Optional.of(vehicle));

    listener.on(stamped("EB-601", MESSAGE_1, EMITTED_AT.plusSeconds(180)));
    listener.on(stamped("EB-601", MESSAGE_2, EMITTED_AT.plusSeconds(185)));
    listener.on(stamped("EB-601", MESSAGE_3, EMITTED_AT.plusSeconds(190)));

    assertThat(warningsAhead(output)).isEqualTo(1);
  }

  @Requirement("RIA-59")
  @Test
  void shouldWarnAgainWhenAVehicleIsAheadAfterAReadingWasApplied(CapturedOutput output) {
    var vehicle = Vehicle.register("EB-601", VehicleType.E_BIKE, UUID.randomUUID());
    when(vehicles.findByCodeForUpdate("EB-601")).thenReturn(Optional.of(vehicle));

    listener.on(stamped("EB-601", MESSAGE_1, EMITTED_AT.plusSeconds(180)));
    listener.on(stamped("EB-601", MESSAGE_2, EMITTED_AT));
    listener.on(stamped("EB-601", MESSAGE_3, EMITTED_AT.plusSeconds(180)));

    assertThat(vehicle.battery()).isEqualTo(BatteryLevel.of(64));
    assertThat(warningsAhead(output)).isEqualTo(2);
  }

  @Requirement("RIA-59")
  @Test
  void shouldWarnOnceForEachVehicleAheadOfTheServerClock(CapturedOutput output) {
    when(vehicles.findByCodeForUpdate("EB-601"))
        .thenReturn(Optional.of(Vehicle.register("EB-601", VehicleType.E_BIKE, UUID.randomUUID())));
    when(vehicles.findByCodeForUpdate("EB-602"))
        .thenReturn(Optional.of(Vehicle.register("EB-602", VehicleType.E_BIKE, UUID.randomUUID())));

    listener.on(stamped("EB-601", MESSAGE_1, EMITTED_AT.plusSeconds(180)));
    listener.on(stamped("EB-602", MESSAGE_2, EMITTED_AT.plusSeconds(180)));

    assertThat(warningsAhead(output)).isEqualTo(2);
  }

  @Requirement("RIA-58")
  @Test
  void shouldNotLogAWarningForAReadingWithinAMinuteAhead(CapturedOutput output) {
    var vehicle = Vehicle.register("EB-601", VehicleType.E_BIKE, UUID.randomUUID());
    when(vehicles.findByCodeForUpdate("EB-601")).thenReturn(Optional.of(vehicle));
    var slightlyAhead =
        new VehicleTelemetryReceived(
            "EB-601",
            "9a1b2c3d-4e5f-4a6b-8c7d-0e1f2a3b4c5d",
            EMITTED_AT.plusSeconds(60),
            64,
            null,
            "LOCKED",
            40.6405,
            -8.6538);

    listener.on(slightlyAhead);

    assertThat(vehicle.battery()).isEqualTo(BatteryLevel.of(64));
    assertThat(output.getAll()).doesNotContain("ahead of the server clock");
  }

  @Requirement("RIA-59")
  @Test
  void shouldIgnoreAReadingForAnUnknownVehicle() {
    when(vehicles.findByCodeForUpdate("EB-999")).thenReturn(Optional.empty());

    assertThatCode(() -> listener.on(reading("EB-999", 18))).doesNotThrowAnyException();
  }

  @Requirement("RIA-58")
  @Test
  void shouldRecordTheWholeReadingOnTheVehicle() {
    var hub = UUID.fromString("ded64655-0ca3-5c5c-9dd8-c641407a63c5");
    var vehicle = Vehicle.register("EB-601", VehicleType.E_BIKE, hub);
    when(vehicles.findByCodeForUpdate("EB-601")).thenReturn(Optional.of(vehicle));

    listener.on(
        new VehicleTelemetryReceived(
            "EB-601",
            "3f6c1d2e-7a4b-4c1d-9e2f-0a1b2c3d4e5f",
            EMITTED_AT,
            64,
            hub.toString(),
            "LOCKED",
            40.64,
            -8.65));

    assertThat(vehicle.battery()).isEqualTo(BatteryLevel.of(64));
    assertThat(vehicle.getLockState()).isEqualTo(LockState.LOCKED);
    assertThat(vehicle.getReportedHubId()).isEqualTo(hub);
    assertThat(vehicle.getLatitude()).isEqualTo(40.64);
    assertThat(vehicle.getLongitude()).isEqualTo(-8.65);
  }

  // A QoS 1 redelivery, here with the id in upper case: the same message, so applied once.
  @Requirement("RIA-58")
  @Test
  void shouldIgnoreARedeliveredMessage() {
    var vehicle = Vehicle.register("EB-601", VehicleType.E_BIKE, UUID.randomUUID());
    when(vehicles.findByCodeForUpdate("EB-601")).thenReturn(Optional.of(vehicle));
    listener.on(reading("EB-601", 64));

    listener.on(
        new VehicleTelemetryReceived(
            "EB-601",
            "3F6C1D2E-7A4B-4C1D-9E2F-0A1B2C3D4E5F",
            EMITTED_AT,
            30,
            null,
            "UNLOCKED",
            40.64,
            -8.65));

    assertThat(vehicle.battery()).isEqualTo(BatteryLevel.of(64));
    assertThat(vehicle.getLockState()).isEqualTo(LockState.LOCKED);
  }

  private static VehicleTelemetryReceived lockedAt(UUID hub) {
    return new VehicleTelemetryReceived(
        "EB-601",
        "3f6c1d2e-7a4b-4c1d-9e2f-0a1b2c3d4e5f",
        EMITTED_AT,
        64,
        hub.toString(),
        "LOCKED",
        40.64,
        -8.65);
  }

  @Requirement("RIA-58")
  @Test
  void shouldSendADockedBikeLockedAtAnotherHubBackToItsHub() {
    var hub = UUID.fromString("ded64655-0ca3-5c5c-9dd8-c641407a63c5");
    var vehicle = Vehicle.register("EB-601", VehicleType.E_BIKE, hub);
    when(vehicles.findByCodeForUpdate("EB-601")).thenReturn(Optional.of(vehicle));

    listener.on(lockedAt(UUID.fromString("00000000-0000-0000-0000-00000000a582")));

    verify(events).publishEvent(new MisplacedVehicle("EB-601", hub));
  }

  @Requirement("RIA-58")
  @Test
  void shouldNotSendABikeLockedAtItsOwnHubAnywhere() {
    var hub = UUID.fromString("ded64655-0ca3-5c5c-9dd8-c641407a63c5");
    var vehicle = Vehicle.register("EB-601", VehicleType.E_BIKE, hub);
    when(vehicles.findByCodeForUpdate("EB-601")).thenReturn(Optional.of(vehicle));

    listener.on(lockedAt(hub));

    verify(events, never()).publishEvent(any(Object.class));
  }
}
